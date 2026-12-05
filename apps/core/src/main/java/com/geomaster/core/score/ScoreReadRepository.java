package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Small account-scoped reads behind the score endpoints (geo-score REQ-12, REQ-13, REQ-16). */
@Repository
public class ScoreReadRepository {

    /** A brand's current display name and kind (also for since-deleted competitors). */
    public record BrandName(String name, String kind) {
    }

    private final JdbcClient db;

    public ScoreReadRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean projectInAccount(UUID accountId, UUID projectId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM project WHERE id = :p AND account_id = :a)")
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    public boolean scanActive(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM scan
                               WHERE project_id = :p AND account_id = :a AND status IN ('queued', 'running'))
                """)
                .param("p", projectId).param("a", accountId).query(Boolean.class).single();
    }

    /**
     * Sum of the point ranges of the project's open and in-progress recommendations (recommendations
     * REQ-19), {low, high}; {0, 0} when there are none.
     */
    public double[] openRecommendationPoints(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT coalesce(sum(points_low), 0), coalesce(sum(points_high), 0) FROM recommendation
                WHERE account_id = :a AND project_id = :p AND status IN ('open', 'in_progress')
                """).param("a", accountId).param("p", projectId)
                .query((rs, i) -> new double[] {rs.getDouble(1), rs.getDouble(2)}).single();
    }

    /** One stored snapshot as a history point; score fields are null when {@code scoreN} is 0. */
    public record StoredPoint(UUID scanId, Instant finishedAt, String formulaVersion, BigDecimal score,
                              BigDecimal low, BigDecimal high, int scoreN, String versionsJson) {
    }

    /**
     * The project's snapshots whose window ends at or after {@code since} (null = all), oldest first.
     * A scan with snapshots for several formula versions contributes only its latest computed one.
     */
    public List<StoredPoint> snapshots(UUID accountId, UUID projectId, Instant since) {
        return db.sql("""
                SELECT * FROM (
                    SELECT DISTINCT ON (ss.scan_id) ss.scan_id, s.finished_at, ss.formula_version, ss.score,
                           ss.score_low, ss.score_high, ss.score_n, ss.versions::text AS versions
                    FROM score_snapshot ss
                    JOIN scan s ON s.id = ss.scan_id AND s.account_id = ss.account_id
                    WHERE ss.account_id = :a AND ss.project_id = :p
                      AND s.finished_at >= :since
                    ORDER BY ss.scan_id, ss.computed_at DESC
                ) latest
                ORDER BY finished_at, scan_id
                """)
                .param("a", accountId).param("p", projectId)
                .param("since", OffsetDateTime.ofInstant(since == null ? Instant.EPOCH : since, ZoneOffset.UTC))
                .query((rs, i) -> new StoredPoint(rs.getObject(1, UUID.class),
                        rs.getObject(2, OffsetDateTime.class).toInstant(), rs.getString(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getInt(7), rs.getString(8)))
                .list();
    }

    /** True when the project has a snapshot whose window ends before {@code before}. */
    public boolean snapshotBefore(UUID accountId, UUID projectId, Instant before) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM score_snapshot ss
                               JOIN scan s ON s.id = ss.scan_id AND s.account_id = ss.account_id
                               WHERE ss.account_id = :a AND ss.project_id = :p AND s.finished_at < :before)
                """)
                .param("a", accountId).param("p", projectId).param("before", OffsetDateTime.ofInstant(before, ZoneOffset.UTC))
                .query(Boolean.class).single();
    }

    public Map<UUID, BrandName> brandNames(UUID accountId, Collection<UUID> ids) {
        Map<UUID, BrandName> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        db.sql("SELECT id, name, kind FROM brand WHERE account_id = :a AND id = ANY(CAST(:ids AS uuid[]))")
                .param("a", accountId).param("ids", ids.toArray(UUID[]::new))
                .query((rs, i) -> names.put(rs.getObject(1, UUID.class), new BrandName(rs.getString(2), rs.getString(3))))
                .list();
        return names;
    }
}
