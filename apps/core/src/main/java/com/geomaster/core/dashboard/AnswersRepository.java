package com.geomaster.core.dashboard;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Account-scoped reads of literal answers with their mentions and citations (dashboard REQ-1..REQ-3,
 * REQ-8). One query for the page, one each for its mentions and citations: no N+1.
 */
@Repository
public class AnswersRepository {

    /** Filters already validated; null = not filtered. {@code unitId} selects one answer. */
    public record Query(UUID accountId, UUID projectId, UUID[] scanIds, UUID unitId, String engine, String locale,
                        String topic, UUID promptId, Boolean mentioned, UUID brandId, Cursor after, int limit) {
    }

    /** Keyset position: the scan's creation time and the unit id, both descending. */
    public record Cursor(OffsetDateTime scanCreatedAt, UUID unitId) {
    }

    /** An answer row before its mentions and citations are attached. */
    public record Row(AnswerView answer, OffsetDateTime scanCreatedAt, UUID llmCallId) {
    }

    private final JdbcClient db;

    public AnswersRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean scanInProject(UUID accountId, UUID projectId, UUID scanId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM scan WHERE id = :s AND project_id = :p AND account_id = :a)")
                .param("s", scanId).param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    /** Up to {@code limit} answers, newest scan first, with mentions and citations attached. */
    public List<Row> page(Query q) {
        List<Row> rows = db.sql("""
                SELECT u.id, u.scan_id, u.prompt_id, pv.text, p.topic, u.engine, c.model, c.model_version, u.locale,
                       u.sample, c.answer_text, c.created_at, u.cache_hit,
                       CASE WHEN e.status IN ('done', 'failed') THEN e.status ELSE 'pending' END AS extraction,
                       c.search_suggestions_html, c.search_count, c.id AS call_id, s.created_at AS scan_created
                FROM scan_unit u
                JOIN scan s ON s.id = u.scan_id AND s.account_id = u.account_id
                JOIN llm_call c ON c.id = u.llm_call_id
                JOIN prompt p ON p.id = u.prompt_id AND p.account_id = u.account_id
                JOIN prompt_version pv ON pv.prompt_id = u.prompt_id AND pv.version = u.prompt_version
                                      AND pv.account_id = u.account_id
                LEFT JOIN answer_extraction e ON e.llm_call_id = u.llm_call_id
                                             AND e.extractor_version = s.versions -> 'extractor' ->> 'version'
                WHERE u.account_id = :a AND s.project_id = :p AND u.status = 'done'
                  AND (:allScans OR u.scan_id = ANY(CAST(:scans AS uuid[])))
                  AND (CAST(:unit AS uuid) IS NULL OR u.id = CAST(:unit AS uuid))
                  AND (CAST(:engine AS text) IS NULL OR u.engine = CAST(:engine AS text))
                  AND (CAST(:locale AS text) IS NULL OR u.locale = CAST(:locale AS text))
                  AND (CAST(:topic AS text) IS NULL OR p.topic = CAST(:topic AS text))
                  AND (CAST(:prompt AS uuid) IS NULL OR u.prompt_id = CAST(:prompt AS uuid))
                  AND (CAST(:mentioned AS boolean) IS NULL OR CAST(:mentioned AS boolean) = EXISTS (
                        SELECT 1 FROM scan_mention m JOIN brand b ON b.id = m.brand_id AND b.account_id = m.account_id
                        WHERE m.scan_unit_id = u.id AND m.account_id = u.account_id AND b.kind = 'own'))
                  AND (CAST(:brand AS uuid) IS NULL OR EXISTS (
                        SELECT 1 FROM scan_mention m
                        WHERE m.scan_unit_id = u.id AND m.account_id = u.account_id AND m.brand_id = CAST(:brand AS uuid)))
                  AND (CAST(:afterAt AS timestamptz) IS NULL
                       OR (s.created_at, u.id) < (CAST(:afterAt AS timestamptz), CAST(:afterId AS uuid)))
                ORDER BY s.created_at DESC, u.id DESC
                LIMIT :limit
                """)
                .param("a", q.accountId()).param("p", q.projectId())
                .param("allScans", q.scanIds() == null)
                .param("scans", q.scanIds() == null ? new UUID[0] : q.scanIds())
                .param("unit", q.unitId()).param("engine", q.engine()).param("locale", q.locale())
                .param("topic", q.topic()).param("prompt", q.promptId()).param("mentioned", q.mentioned())
                .param("brand", q.brandId())
                .param("afterAt", q.after() == null ? null : q.after().scanCreatedAt())
                .param("afterId", q.after() == null ? null : q.after().unitId())
                .param("limit", q.limit())
                .query((rs, i) -> {
                    String engine = rs.getString(6);
                    String html = "gemini".equals(engine) ? rs.getString(15) : null;
                    int searches = rs.getInt(16);
                    var answer = new AnswerView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), engine, rs.getString(7),
                            rs.getString(8), rs.getString(9), rs.getInt(10), rs.getString(11),
                            rs.getObject(12, OffsetDateTime.class), rs.getBoolean(13), rs.getString(14),
                            new ArrayList<>(), new ArrayList<>(), html,
                            "gemini".equals(engine) && searches > 0 && html == null);
                    return new Row(answer, rs.getObject(18, OffsetDateTime.class), rs.getObject(17, UUID.class));
                })
                .list();
        attach(q.accountId(), rows);
        return rows;
    }

    private void attach(UUID accountId, List<Row> rows) {
        if (rows.isEmpty()) {
            return;
        }
        Map<UUID, AnswerView> byUnit = new HashMap<>();
        rows.forEach(r -> byUnit.put(r.answer().unitId(), r.answer()));
        UUID[] units = byUnit.keySet().toArray(UUID[]::new);

        db.sql("""
                SELECT m.scan_unit_id, m.brand_id, COALESCE(b.name, m.extracted_name),
                       COALESCE(b.kind, 'untracked'), m.position, m.sentiment, m.recommended, ab.evidence
                FROM scan_mention m
                LEFT JOIN brand b ON b.id = m.brand_id AND b.account_id = m.account_id
                LEFT JOIN answer_brand ab ON ab.extraction_id = m.extraction_id AND ab.ordinal = m.ordinal
                WHERE m.account_id = :a AND m.scan_unit_id = ANY(CAST(:units AS uuid[]))
                ORDER BY m.scan_unit_id, m.position, m.ordinal
                """)
                .param("a", accountId).param("units", units)
                .query((rs, i) -> byUnit.get(rs.getObject(1, UUID.class)).mentions().add(new AnswerView.AnswerMention(
                        rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6),
                        rs.getBoolean(7), rs.getString(8))))
                .list();

        db.sql("""
                SELECT sc.scan_unit_id, sc.url, t.title, sc.domain, sc.class
                FROM scan_citation sc
                JOIN scan_unit u ON u.id = sc.scan_unit_id AND u.account_id = sc.account_id
                LEFT JOIN LATERAL (SELECT lc.title FROM llm_call_citation lc
                                   WHERE lc.llm_call_id = u.llm_call_id AND lc.url = sc.url
                                   ORDER BY lc.position LIMIT 1) t ON true
                WHERE sc.account_id = :a AND sc.scan_unit_id = ANY(CAST(:units AS uuid[]))
                ORDER BY sc.scan_unit_id, sc.url
                """)
                .param("a", accountId).param("units", units)
                .query((rs, i) -> byUnit.get(rs.getObject(1, UUID.class)).citations().add(new AnswerView.AnswerCitation(
                        rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5))))
                .list();
    }
}
