package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Reads the answers of a {@link ScoreWindow} as {@link AnswerFact}s (geo-score design, REQ-7, REQ-8).
 * An answer has data when its unit is {@code done} and its answer has a {@code done} extraction for
 * the extractor version its scan was analysed with; other done units are answers without data,
 * counted but kept out of every denominator. Every query filters by the window's account (NFR-05).
 * A same-day rescan reuses the shared-cache answer (FR-SCN-04): units of the window that point at
 * the same provider call for the same prompt are one answer, counted once at its earliest scan.
 */
@Repository
public class AnswerFactRepository {

    /** The own brand and the competitors to report for a window, competitors in creation order. */
    public record Brands(UUID own, List<UUID> competitors) {
    }

    /** Keeps {@code u} only if no earlier done unit of the window holds the same answer for the prompt. */
    private static final String FIRST_COPY = """
            AND NOT EXISTS (SELECT 1 FROM scan_unit d
                            JOIN scan ds ON ds.id = d.scan_id AND ds.account_id = d.account_id
                            WHERE d.account_id = u.account_id AND d.scan_id = ANY(CAST(:ids AS uuid[]))
                              AND d.status = 'done' AND d.llm_call_id = u.llm_call_id AND d.prompt_id = u.prompt_id
                              AND (ds.finished_at, d.id) < (s.finished_at, u.id))
            """;

    private final JdbcClient db;

    public AnswerFactRepository(JdbcClient db) {
        this.db = db;
    }

    public List<AnswerFact> facts(ScoreWindow w) {
        return facts(w.accountId(), w.scanIds());
    }

    /** The answers of {@code scanIds}, for views that read more than the score window. */
    public List<AnswerFact> facts(UUID accountId, UUID[] scanIds) {
        return db.sql("""
                SELECT u.id, u.scan_id, u.prompt_id, u.locale, p.topic, u.engine, c.model_version,
                       m.own_position, m.competitors, coalesce(m.untracked, 0) AS untracked,
                       coalesce(ct.cited, false) AS cited, coalesce(ct.own_cited, false) AS own_cited
                FROM scan_unit u
                JOIN scan s ON s.id = u.scan_id AND s.account_id = u.account_id
                JOIN answer_extraction e ON e.llm_call_id = u.llm_call_id AND e.status = 'done'
                                        AND e.extractor_version = s.versions -> 'extractor' ->> 'version'
                JOIN llm_call c ON c.id = u.llm_call_id
                JOIN prompt p ON p.id = u.prompt_id AND p.account_id = u.account_id
                LEFT JOIN LATERAL (
                    SELECT min(sm.position) FILTER (WHERE b.kind = 'own') AS own_position,
                           array_agg(sm.brand_id) FILTER (WHERE b.kind = 'competitor') AS competitors,
                           count(*) FILTER (WHERE sm.brand_id IS NULL) AS untracked
                    FROM scan_mention sm
                    LEFT JOIN brand b ON b.id = sm.brand_id AND b.account_id = sm.account_id
                    WHERE sm.scan_unit_id = u.id AND sm.account_id = u.account_id
                ) m ON true
                LEFT JOIN LATERAL (
                    SELECT true AS cited, bool_or(sc.class = 'own') AS own_cited
                    FROM scan_citation sc
                    WHERE sc.scan_unit_id = u.id AND sc.account_id = u.account_id
                    HAVING count(*) > 0
                ) ct ON true
                WHERE u.account_id = :a AND u.scan_id = ANY(CAST(:ids AS uuid[])) AND u.status = 'done'
                """ + FIRST_COPY + """
                ORDER BY s.finished_at, u.id
                """)
                .param("a", accountId).param("ids", scanIds)
                .query((rs, i) -> new AnswerFact(
                        rs.getObject("id", UUID.class), rs.getObject("scan_id", UUID.class),
                        rs.getObject("prompt_id", UUID.class), rs.getString("locale"), rs.getString("topic"),
                        rs.getString("engine"), rs.getString("model_version"),
                        rs.getObject("own_position", Integer.class), uuids(rs.getArray("competitors")),
                        rs.getInt("untracked"), rs.getBoolean("cited"), rs.getBoolean("own_cited")))
                .list();
    }

    /** Done units without data in one engine × language × topic cell of the window. */
    public record WithoutData(String engine, String locale, String topic, int count) {
    }

    /** Done units of the window whose answer has no done extraction for its scan's extractor version. */
    public int answersWithoutData(ScoreWindow w) {
        return withoutData(w).stream().mapToInt(WithoutData::count).sum();
    }

    /** {@link #answersWithoutData} per engine, language and topic, so filtered views can count them. */
    public List<WithoutData> withoutData(ScoreWindow w) {
        return db.sql("""
                SELECT u.engine, u.locale, p.topic, count(*) AS n FROM scan_unit u
                JOIN scan s ON s.id = u.scan_id AND s.account_id = u.account_id
                JOIN prompt p ON p.id = u.prompt_id AND p.account_id = u.account_id
                WHERE u.account_id = :a AND u.scan_id = ANY(CAST(:ids AS uuid[])) AND u.status = 'done'
                  AND NOT EXISTS (SELECT 1 FROM answer_extraction e
                                  WHERE e.llm_call_id = u.llm_call_id AND e.status = 'done'
                                    AND e.extractor_version = s.versions -> 'extractor' ->> 'version')
                """ + FIRST_COPY + """
                GROUP BY u.engine, u.locale, p.topic
                """)
                .param("a", w.accountId()).param("ids", w.scanIds())
                .query((rs, i) -> new WithoutData(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4)))
                .list();
    }

    /**
     * The own brand and the competitors to report: every active competitor, plus deleted ones the
     * window still mentions, so a snapshot keeps the brands it saw (soft delete).
     */
    public Brands brands(ScoreWindow w) {
        UUID own = db.sql("""
                SELECT id FROM brand
                WHERE account_id = :a AND project_id = :p AND kind = 'own' AND deleted_at IS NULL
                """)
                .param("a", w.accountId()).param("p", w.projectId()).query(UUID.class).single();
        List<UUID> competitors = db.sql("""
                SELECT b.id FROM brand b
                WHERE b.account_id = :a AND b.project_id = :p AND b.kind = 'competitor'
                  AND (b.deleted_at IS NULL
                       OR EXISTS (SELECT 1 FROM scan_mention sm
                                  WHERE sm.brand_id = b.id AND sm.account_id = :a
                                    AND sm.scan_id = ANY(CAST(:ids AS uuid[]))))
                ORDER BY b.created_at, b.id
                """)
                .param("a", w.accountId()).param("p", w.projectId()).param("ids", w.scanIds())
                .query(UUID.class).list();
        return new Brands(own, competitors);
    }

    private static Set<UUID> uuids(Array array) throws SQLException {
        if (array == null) {
            return Set.of();
        }
        try {
            return Set.of((UUID[]) array.getArray());
        } finally {
            array.free();
        }
    }
}
