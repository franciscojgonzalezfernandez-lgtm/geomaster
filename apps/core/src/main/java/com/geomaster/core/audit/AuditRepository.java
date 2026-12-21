package com.geomaster.core.audit;

import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Array;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The {@code web_audit} queue and results (web-audit REQ-2, REQ-4, REQ-5, REQ-7, ADR-0004). Claims run
 * across accounts with {@code SKIP LOCKED}; a claimed row is {@code running} with a lease and its
 * {@code attempts} value is the claim's token, so a worker that lost its lease cannot write.
 */
public class AuditRepository {

    /** A claimed audit. */
    public record Job(UUID id, UUID accountId, UUID projectId, String domain, List<String> locales, int attempt) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient db;

    public AuditRepository(JdbcClient db) {
        this.db = db;
    }

    /**
     * Queue a scheduled audit for active projects with no audit created within {@code maxAge} and none
     * queued or running (REQ-5). Returns how many were queued.
     */
    public int enqueueStale(Duration maxAge, int limit) {
        return db.sql("""
                INSERT INTO web_audit (account_id, project_id, trigger)
                SELECT p.account_id, p.id, 'schedule' FROM project p
                 WHERE p.status = 'active'
                   AND NOT EXISTS (SELECT 1 FROM web_audit a
                                    WHERE a.project_id = p.id
                                      AND (a.status IN ('queued', 'running')
                                           OR a.created_at > now() - make_interval(secs => :age)))
                 ORDER BY p.created_at
                 LIMIT :limit
                ON CONFLICT (project_id) WHERE status IN ('queued', 'running') DO NOTHING
                """).param("age", maxAge.toSeconds()).param("limit", limit).update();
    }

    /** Claim due audits; expired leases past {@code maxAttempts} fail first. */
    public List<Job> claim(int limit, Duration lease, int maxAttempts) {
        db.sql("""
                UPDATE web_audit SET status = 'failed', reason = COALESCE(reason, 'max_attempts'),
                                     locked_until = NULL, finished_at = now()
                 WHERE id IN (SELECT id FROM web_audit
                               WHERE status = 'running' AND attempts >= :max AND locked_until < now()
                               FOR UPDATE SKIP LOCKED)
                """).param("max", maxAttempts).update();
        return db.sql("""
                UPDATE web_audit w SET status = 'running', attempts = w.attempts + 1,
                                       locked_until = now() + make_interval(secs => :lease)
                  FROM (SELECT a.id FROM web_audit a
                         WHERE (a.status = 'queued' AND a.next_attempt_at <= now())
                            OR (a.status = 'running' AND a.locked_until < now())
                         ORDER BY a.next_attempt_at
                         LIMIT :limit
                         FOR UPDATE SKIP LOCKED) due,
                       project p
                 WHERE w.id = due.id AND p.id = w.project_id AND p.account_id = w.account_id
                RETURNING w.id, w.account_id, w.project_id, p.domain, w.attempts,
                          ARRAY(SELECT l.locale FROM project_language l WHERE l.project_id = w.project_id ORDER BY l.locale) AS locales
                """).param("lease", lease.toSeconds()).param("limit", limit)
                .query((rs, n) -> new Job(rs.getObject("id", UUID.class), rs.getObject("account_id", UUID.class),
                        rs.getObject("project_id", UUID.class), rs.getString("domain"), strings(rs.getArray("locales")),
                        rs.getInt("attempts")))
                .list();
    }

    private static List<String> strings(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object o : (Object[]) array.getArray()) {
            out.add((String) o);
        }
        return List.copyOf(out);
    }

    /** Store a finished audit; false when the lease was lost. */
    public boolean complete(Job job, AuditResult result) {
        return db.sql("""
                UPDATE web_audit SET status = 'done', reason = NULL, version = :v, score = :s,
                                     checks = CAST(:c AS jsonb), locked_until = NULL, finished_at = now()
                 WHERE id = :id AND account_id = :a AND status = 'running' AND attempts = :t
                """).param("v", result.version()).param("s", result.score()).param("c", checksJson(result))
                .param("id", job.id()).param("a", job.accountId()).param("t", job.attempt()).update() == 1;
    }

    /** Give up on this audit (REQ-4): the last done audit of the project keeps its score. */
    public boolean fail(Job job, String reason) {
        return db.sql("""
                UPDATE web_audit SET status = 'failed', reason = :r, locked_until = NULL, finished_at = now()
                 WHERE id = :id AND account_id = :a AND status = 'running' AND attempts = :t
                """).param("r", reason).param("id", job.id()).param("a", job.accountId()).param("t", job.attempt())
                .update() == 1;
    }

    /** Put the audit back in the queue after {@code delay}. */
    public boolean retryLater(Job job, String reason, Duration delay) {
        return db.sql("""
                UPDATE web_audit SET status = 'queued', reason = :r, locked_until = NULL,
                                     next_attempt_at = now() + make_interval(secs => :d)
                 WHERE id = :id AND account_id = :a AND status = 'running' AND attempts = :t
                """).param("r", reason).param("d", delay.toSeconds()).param("id", job.id())
                .param("a", job.accountId()).param("t", job.attempt()).update() == 1;
    }

    /** The latest done audit of a project. */
    public record Done(UUID id, String version, double score, String checks, OffsetDateTime finishedAt) {}

    /** The latest audit of a project in any state. */
    public record Attempt(String status, String reason, OffsetDateTime requestedAt, OffsetDateTime finishedAt) {}

    public Optional<Done> latestDone(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT id, version, score, checks::text, finished_at FROM web_audit
                WHERE account_id = :a AND project_id = :p AND status = 'done'
                ORDER BY finished_at DESC, id
                LIMIT 1
                """).param("a", accountId).param("p", projectId)
                .query((rs, n) -> new Done(rs.getObject(1, UUID.class), rs.getString(2), rs.getDouble(3), rs.getString(4),
                        rs.getObject(5, OffsetDateTime.class)))
                .optional();
    }

    public Optional<Attempt> latestAttempt(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT status, reason, created_at, finished_at FROM web_audit
                WHERE account_id = :a AND project_id = :p
                ORDER BY created_at DESC, id
                LIMIT 1
                """).param("a", accountId).param("p", projectId)
                .query((rs, n) -> new Attempt(rs.getString(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class),
                        rs.getObject(4, OffsetDateTime.class)))
                .optional();
    }

    public enum Request { QUEUED, ALREADY_ACTIVE, TOO_SOON }

    /**
     * Queue a manual audit (REQ-6) unless one is queued or running, or one finished within {@code minInterval}.
     */
    public Request requestManual(UUID accountId, UUID projectId, Duration minInterval) {
        int queued = db.sql("""
                INSERT INTO web_audit (account_id, project_id, trigger)
                SELECT :a, :p, 'manual'
                 WHERE NOT EXISTS (SELECT 1 FROM web_audit
                                    WHERE account_id = :a AND project_id = :p
                                      AND (status IN ('queued', 'running')
                                           OR finished_at > now() - make_interval(secs => :min)))
                ON CONFLICT (project_id) WHERE status IN ('queued', 'running') DO NOTHING
                """).param("a", accountId).param("p", projectId).param("min", minInterval.toSeconds()).update();
        if (queued == 1) {
            return Request.QUEUED;
        }
        boolean active = db.sql("""
                SELECT EXISTS (SELECT 1 FROM web_audit WHERE account_id = :a AND project_id = :p
                                                        AND status IN ('queued', 'running'))
                """).param("a", accountId).param("p", projectId).query(Boolean.class).single();
        return active ? Request.ALREADY_ACTIVE : Request.TOO_SOON;
    }

    /** Checks as stored: {@code [{id, weight, outcome: pass|partial|fail|not_applicable, fraction, evidence}]}. */
    static String checksJson(AuditResult result) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (AuditResult.Check c : result.checks()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id());
            m.put("weight", c.weight());
            m.put("outcome", c.outcome().name().toLowerCase(Locale.ROOT));
            m.put("fraction", c.fraction());
            m.put("evidence", c.evidence());
            out.add(m);
        }
        return JSON.writeValueAsString(out);
    }
}
