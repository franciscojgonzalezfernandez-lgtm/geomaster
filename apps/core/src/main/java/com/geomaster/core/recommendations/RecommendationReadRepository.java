package com.geomaster.core.recommendations;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Account-scoped reads and status changes for the recommendations API (recommendations REQ-20, REQ-21). */
@Repository
public class RecommendationReadRepository {

    /** One stored recommendation; JSON columns as text. */
    public record Stored(UUID id, String key, String type, String target, String locale, String status,
                         BigDecimal priority, String label, String impact, String effort, String confidence,
                         BigDecimal pointsLow, BigDecimal pointsHigh, String affected, String evidence, String text,
                         int scansOpen, OffsetDateTime statusChangedAt, String verification) {
    }

    /** The project's latest generation run. */
    public record LatestRun(UUID scanId, String status, String reason) {
    }

    /** Engine and prompt text of an answer, for evidence. */
    public record UnitInfo(String engine, String promptText) {
    }

    private static final String COLUMNS = """
            id, key, type, target::text, measurement_locale, status, priority, priority_label, impact, effort,
            confidence, points_low, points_high, affected::text, evidence::text, text::text, scans_open, status_changed_at,
            verification::text
            """;

    private final JdbcClient db;

    public RecommendationReadRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean projectInAccount(UUID accountId, UUID projectId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM project WHERE id = :p AND account_id = :a)")
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    public boolean hasAnalysedScan(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM scan WHERE account_id = :a AND project_id = :p AND scope = 'full'
                               AND analysed_at IS NOT NULL AND status IN ('completed', 'partial'))
                """).param("a", accountId).param("p", projectId).query(Boolean.class).single();
    }

    public Optional<LatestRun> latestRun(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT scan_id, status, reason FROM recommendation_run
                WHERE account_id = :a AND project_id = :p ORDER BY created_at DESC, id DESC LIMIT 1
                """).param("a", accountId).param("p", projectId)
                .query((rs, i) -> new LatestRun(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .optional();
    }

    /** All of a project's recommendations, highest priority first. */
    public List<Stored> list(UUID accountId, UUID projectId) {
        return db.sql("SELECT " + COLUMNS + """
                 FROM recommendation WHERE account_id = :a AND project_id = :p
                ORDER BY priority DESC, key
                """).param("a", accountId).param("p", projectId).query(RecommendationReadRepository::row).list();
    }

    public Optional<Stored> get(UUID accountId, UUID projectId, UUID id) {
        return db.sql("SELECT " + COLUMNS + " FROM recommendation WHERE account_id = :a AND project_id = :p AND id = :id")
                .param("a", accountId).param("p", projectId).param("id", id)
                .query(RecommendationReadRepository::row).optional();
    }

    /**
     * Moves a recommendation from {@code from} to {@code to}; false when it changed meanwhile. On done,
     * {@code done_at} and the baseline (REQ-13) are set; leaving the done states clears them and any
     * verification.
     */
    public boolean changeStatus(UUID accountId, UUID projectId, UUID id, String from, String to, String baseline) {
        return db.sql("""
                UPDATE recommendation SET status = :to, status_changed_at = now(), updated_at = now(),
                    done_at = CASE WHEN :to = 'done' THEN now() ELSE NULL END,
                    baseline = CASE WHEN :to = 'done' THEN CAST(:baseline AS jsonb) ELSE NULL END,
                    verification = NULL
                WHERE account_id = :a AND project_id = :p AND id = :id AND status = :from
                """).param("to", to).param("from", from).param("baseline", baseline).param("a", accountId)
                .param("p", projectId).param("id", id).update() > 0;
    }

    public Map<UUID, String> promptTexts(UUID accountId, List<UUID> promptIds) {
        Map<UUID, String> out = new HashMap<>();
        if (promptIds.isEmpty()) {
            return out;
        }
        db.sql("""
                SELECT DISTINCT ON (prompt_id) prompt_id, text FROM prompt_version
                WHERE account_id = :a AND prompt_id = ANY(CAST(:ids AS uuid[]))
                ORDER BY prompt_id, version DESC
                """).param("a", accountId).param("ids", promptIds.toArray(UUID[]::new))
                .query((rs, i) -> Map.entry(rs.getObject(1, UUID.class), rs.getString(2)))
                .list().forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    public Map<UUID, UnitInfo> units(UUID accountId, List<UUID> unitIds) {
        Map<UUID, UnitInfo> out = new HashMap<>();
        if (unitIds.isEmpty()) {
            return out;
        }
        db.sql("""
                SELECT u.id, u.engine, pv.text FROM scan_unit u
                JOIN prompt_version pv ON pv.prompt_id = u.prompt_id AND pv.version = u.prompt_version
                                      AND pv.account_id = u.account_id
                WHERE u.account_id = :a AND u.id = ANY(CAST(:ids AS uuid[]))
                """).param("a", accountId).param("ids", unitIds.toArray(UUID[]::new))
                .query((rs, i) -> Map.entry(rs.getObject(1, UUID.class), new UnitInfo(rs.getString(2), rs.getString(3))))
                .list().forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    /** Third-party domains cited by the given answers. */
    public List<String> citedDomains(UUID accountId, List<UUID> unitIds) {
        if (unitIds.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                SELECT DISTINCT domain FROM scan_citation
                WHERE account_id = :a AND scan_unit_id = ANY(CAST(:ids AS uuid[])) AND class = 'third_party'
                ORDER BY domain
                """).param("a", accountId).param("ids", unitIds.toArray(UUID[]::new)).query(String.class).list();
    }

    private static Stored row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Stored(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getString(8), rs.getString(9),
                rs.getString(10), rs.getString(11), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getString(14),
                rs.getString(15), rs.getString(16), rs.getInt(17), rs.getObject(18, OffsetDateTime.class),
                rs.getString(19));
    }
}
