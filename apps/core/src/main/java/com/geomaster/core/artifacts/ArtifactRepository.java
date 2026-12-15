package com.geomaster.core.artifacts;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The {@code artifact} table (artifacts data model). Every read and write filters by
 * {@code account_id} (REQ-20). The worker claims rows with {@code FOR UPDATE SKIP LOCKED} and a lease;
 * {@code attempts} is the claim token, so a worker that lost its lease cannot write (ADR-0004).
 */
@Repository
public class ArtifactRepository {

    public record Stored(UUID id, UUID recommendationId, String type, String locale, int version, String status,
                         String reason, String content, String editedContent, String sources, String model,
                         BigDecimal costChf, OffsetDateTime createdAt, OffsetDateTime finishedAt) {
    }

    public record Claimed(UUID id, UUID accountId, UUID projectId, UUID recommendationId, String type, String locale,
                          int attempt) {
    }

    /** The business the artifact is written for; {@code name} falls back to the domain. */
    public record Brand(String name, String domain) {
    }

    /** What the worker stores after one run of the generator. */
    public record Outcome(String content, String sources, String model, long inputTokens, long outputTokens,
                          BigDecimal costChf, String priceVersion) {
    }

    private static final String COLUMNS = """
            id, recommendation_id, type, locale, version, status, reason, content::text AS content,
            edited_content::text AS edited_content, sources::text AS sources, model, cost_chf, created_at, finished_at
            """;

    private final JdbcClient db;

    public ArtifactRepository(JdbcClient db) {
        this.db = db;
    }

    /** Serialises an account's requests inside the caller's transaction, so the monthly count cannot race. */
    public void lockAccount(UUID accountId) {
        db.sql("SELECT pg_advisory_xact_lock(hashtextextended('artifacts:' || :a, 0))")
                .param("a", accountId.toString()).query(Object.class).single();
    }

    /** Artifacts this calendar month that are ready and counted, or still being written (REQ-17). */
    public int usedThisMonth(UUID accountId) {
        return db.sql("""
                SELECT count(*) FROM artifact
                 WHERE account_id = :a AND created_at >= date_trunc('month', now()) AND (counted OR status = 'generating')
                """).param("a", accountId).query(Integer.class).single();
    }

    public boolean generating(UUID accountId, UUID recommendationId, String type) {
        return db.sql("""
                SELECT EXISTS (SELECT 1 FROM artifact WHERE account_id = :a AND recommendation_id = :r AND type = :t
                                AND status = 'generating')
                """).param("a", accountId).param("r", recommendationId).param("t", type).query(Boolean.class).single();
    }

    /** A new version in {@code generating}; the partial unique index answers a race with a duplicate key. */
    public UUID insert(UUID accountId, UUID projectId, UUID recommendationId, String type, String locale) {
        return db.sql("""
                INSERT INTO artifact (account_id, project_id, recommendation_id, type, locale, version)
                SELECT :a, :p, :r, :t, :l, COALESCE(max(version), 0) + 1 FROM artifact
                 WHERE account_id = :a AND recommendation_id = :r AND type = :t AND locale = :l
                RETURNING id
                """).param("a", accountId).param("p", projectId).param("r", recommendationId).param("t", type)
                .param("l", locale).query(UUID.class).single();
    }

    public List<Stored> list(UUID accountId, UUID projectId, UUID recommendationId) {
        return db.sql("SELECT " + COLUMNS + """
                  FROM artifact WHERE account_id = :a AND project_id = :p AND recommendation_id = :r
                 ORDER BY type, version DESC
                """).param("a", accountId).param("p", projectId).param("r", recommendationId).query(Stored.class).list();
    }

    public Optional<Stored> get(UUID accountId, UUID projectId, UUID id) {
        return db.sql("SELECT " + COLUMNS + " FROM artifact WHERE account_id = :a AND project_id = :p AND id = :id")
                .param("a", accountId).param("p", projectId).param("id", id).query(Stored.class).optional();
    }

    /** Stores or clears the user's edit of a ready artifact; false when it is not ready. */
    public boolean edit(UUID accountId, UUID projectId, UUID id, String editedContent) {
        return db.sql("""
                UPDATE artifact SET edited_content = CAST(:e AS jsonb), updated_at = now()
                 WHERE account_id = :a AND project_id = :p AND id = :id AND status = 'ready'
                """).param("e", editedContent).param("a", accountId).param("p", projectId).param("id", id).update() == 1;
    }

    /** Fails rows out of attempts whose lease ran out, then claims due ones. */
    public List<Claimed> claim(int limit, Duration lease, int maxAttempts) {
        db.sql("""
                UPDATE artifact SET status = 'failed', reason = 'max_attempts', lease_until = NULL, finished_at = now(),
                       updated_at = now()
                 WHERE id IN (SELECT id FROM artifact WHERE status = 'generating' AND attempts >= :max
                                 AND lease_until < now() FOR UPDATE SKIP LOCKED)
                """).param("max", maxAttempts).update();
        return db.sql("""
                UPDATE artifact a
                   SET attempts = a.attempts + 1, lease_until = now() + make_interval(secs => :lease), updated_at = now()
                  FROM (SELECT id FROM artifact
                         WHERE status = 'generating' AND next_attempt_at <= now()
                           AND (lease_until IS NULL OR lease_until < now())
                         ORDER BY next_attempt_at, created_at, id LIMIT :limit
                         FOR UPDATE SKIP LOCKED) due
                 WHERE a.id = due.id
                RETURNING a.id, a.account_id, a.project_id, a.recommendation_id, a.type, a.locale, a.attempts AS attempt
                """).param("lease", lease.toSeconds()).param("limit", limit).query(Claimed.class).list();
    }

    /** Ready and counted against the month (REQ-14, REQ-17); tokens and cost add to earlier attempts. */
    public boolean ready(Claimed c, Outcome o) {
        return db.sql("""
                UPDATE artifact SET status = 'ready', reason = NULL, content = CAST(:content AS jsonb),
                       sources = CAST(:sources AS jsonb), counted = true, lease_until = NULL, finished_at = now(),
                       """ + SPEND + """
                 WHERE id = :id AND account_id = :a AND status = 'generating' AND attempts = :attempt
                """).param("content", o.content()).param("sources", o.sources()).params(spend(c, o)).update() == 1;
    }

    /** Failed and not counted (REQ-11); what was spent stays recorded. */
    public boolean failed(Claimed c, String reason, Outcome o) {
        return db.sql("""
                UPDATE artifact SET status = 'failed', reason = :reason, lease_until = NULL, finished_at = now(),
                       """ + SPEND + """
                 WHERE id = :id AND account_id = :a AND status = 'generating' AND attempts = :attempt
                """).param("reason", reason).params(spend(c, o)).update() == 1;
    }

    /** A provider error: try again after {@code delay}, still generating. */
    public boolean retryLater(Claimed c, String reason, Duration delay) {
        return db.sql("""
                UPDATE artifact SET reason = :reason, lease_until = NULL, updated_at = now(),
                       next_attempt_at = now() + make_interval(secs => :delay)
                 WHERE id = :id AND account_id = :a AND status = 'generating' AND attempts = :attempt
                """).param("reason", reason).param("delay", delay.toSeconds()).param("id", c.id())
                .param("a", c.accountId()).param("attempt", c.attempt()).update() == 1;
    }

    private static final String SPEND = """
            model = COALESCE(:model, model), input_tokens = input_tokens + :in, output_tokens = output_tokens + :out,
                   cost_chf = cost_chf + :cost, price_version = COALESCE(:pv, price_version), updated_at = now()
            """;

    private static Map<String, Object> spend(Claimed c, Outcome o) {
        Map<String, Object> m = new HashMap<>();
        m.put("model", o.model());
        m.put("in", o.inputTokens());
        m.put("out", o.outputTokens());
        m.put("cost", o.costChf() == null ? BigDecimal.ZERO : o.costChf());
        m.put("pv", o.priceVersion());
        m.put("id", c.id());
        m.put("a", c.accountId());
        m.put("attempt", c.attempt());
        return m;
    }

    /** The project's own brand name and domain, for the generator. */
    public Optional<Brand> brand(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT b.name, p.domain FROM project p
                  LEFT JOIN brand b ON b.project_id = p.id AND b.account_id = p.account_id AND b.kind = 'own'
                                   AND b.deleted_at IS NULL
                 WHERE p.id = :p AND p.account_id = :a LIMIT 1
                """).param("p", projectId).param("a", accountId)
                .query((rs, i) -> new Brand(rs.getString(1) == null ? rs.getString(2) : rs.getString(1), rs.getString(2)))
                .optional();
    }
}
