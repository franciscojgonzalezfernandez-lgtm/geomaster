package com.geomaster.core.recommendations;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Generation runs and the key merge of recommendations (recommendations REQ-11, REQ-12, REQ-16,
 * REQ-24). Run selection spans accounts (it is the background sweep); every other statement filters
 * by the run's account (NFR-05).
 */
@Repository
public class RecommendationRepository {

    /** A generation run due to execute. */
    public record Run(UUID id, UUID accountId, UUID projectId, UUID scanId, int attempts) {
    }

    /** One recommendation row to insert or merge. JSON columns are already serialised. */
    public record Row(String key, String type, String target, String locale, double priority, String label,
                      String impact, String effort, String confidence, double pointsLow, double pointsHigh,
                      String affected, String evidence, String text) {
    }

    private final JdbcClient db;

    public RecommendationRepository(JdbcClient db) {
        this.db = db;
    }

    /**
     * Creates a pending run for each project's latest analysed scan that has a score snapshot and no run
     * yet. Older scans never get one, so enabling the feature does not replay history.
     */
    public int enqueue() {
        return db.sql("""
                INSERT INTO recommendation_run (account_id, project_id, scan_id)
                SELECT l.account_id, l.project_id, l.id FROM (
                    SELECT DISTINCT ON (s.project_id) s.id, s.account_id, s.project_id
                    FROM scan s
                    WHERE s.scope = 'full' AND s.analysed_at IS NOT NULL AND s.status IN ('completed', 'partial')
                    ORDER BY s.project_id, s.finished_at DESC, s.id DESC
                ) l
                WHERE EXISTS (SELECT 1 FROM score_snapshot ss WHERE ss.scan_id = l.id AND ss.account_id = l.account_id)
                  AND NOT EXISTS (SELECT 1 FROM recommendation_run r WHERE r.scan_id = l.id)
                ON CONFLICT (scan_id) DO NOTHING
                """).update();
    }

    public List<Run> due(int maxAttempts, int limit) {
        return db.sql("""
                SELECT id, account_id, project_id, scan_id, attempts FROM recommendation_run
                WHERE status IN ('pending', 'failed') AND attempts < :max AND next_attempt_at <= now()
                ORDER BY next_attempt_at, id
                LIMIT :limit
                """)
                .param("max", maxAttempts).param("limit", limit)
                .query((rs, i) -> new Run(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getInt(5)))
                .list();
    }

    /** Locks a still-due run for this transaction; false when another sweep holds or finished it. */
    public boolean lock(Run run, int maxAttempts) {
        return db.sql("""
                SELECT 1 FROM recommendation_run
                WHERE id = :id AND account_id = :a AND status IN ('pending', 'failed') AND attempts < :max
                FOR UPDATE SKIP LOCKED
                """)
                .param("id", run.id()).param("a", run.accountId()).param("max", maxAttempts)
                .query(Integer.class).optional().isPresent();
    }

    public void finish(Run run, String status, String reason, int candidates, int written) {
        db.sql("""
                UPDATE recommendation_run
                SET status = :st, reason = :r, candidates = :c, written = :w, attempts = attempts + 1,
                    finished_at = now()
                WHERE id = :id AND account_id = :a
                """)
                .param("st", status).param("r", reason).param("c", candidates).param("w", written)
                .param("id", run.id()).param("a", run.accountId()).update();
    }

    /** A failed attempt: retried with exponential backoff until {@code maxAttempts} (REQ-24). */
    public void fail(Run run, String reason) {
        db.sql("""
                UPDATE recommendation_run
                SET status = 'failed', reason = :r, attempts = attempts + 1, finished_at = now(),
                    next_attempt_at = now() + make_interval(mins => power(2, attempts + 1)::int)
                WHERE id = :id AND account_id = :a AND status IN ('pending', 'failed')
                """)
                .param("r", reason.length() > 200 ? reason.substring(0, 200) : reason)
                .param("id", run.id()).param("a", run.accountId()).update();
    }

    /**
     * Inserts a new recommendation, or refreshes an {@code open} / {@code in_progress} one with the same
     * key (REQ-12). Rows in any other status, {@code dismissed} included, are left alone (REQ-16).
     * Re-running the same scan does not count it twice.
     *
     * @return true when a row was inserted or refreshed
     */
    public boolean merge(Run run, Row r) {
        return db.sql("""
                INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, priority,
                    priority_label, impact, effort, confidence, points_low, points_high, affected, evidence, text,
                    first_scan_id, last_scan_id)
                VALUES (:a, :p, :key, :type, CAST(:target AS jsonb), :locale, :priority, :label, :impact, :effort,
                    :confidence, :low, :high, CAST(:affected AS jsonb), CAST(:evidence AS jsonb), CAST(:text AS jsonb),
                    :scan, :scan)
                ON CONFLICT (project_id, key) DO UPDATE SET
                    target = EXCLUDED.target, priority = EXCLUDED.priority, priority_label = EXCLUDED.priority_label,
                    impact = EXCLUDED.impact, effort = EXCLUDED.effort, confidence = EXCLUDED.confidence,
                    points_low = EXCLUDED.points_low, points_high = EXCLUDED.points_high,
                    affected = EXCLUDED.affected, evidence = EXCLUDED.evidence,
                    text = CASE WHEN recommendation.text ->> 'source' = 'template' THEN EXCLUDED.text
                                ELSE recommendation.text END,
                    scans_open = recommendation.scans_open
                                 + CASE WHEN recommendation.last_scan_id = EXCLUDED.last_scan_id THEN 0 ELSE 1 END,
                    last_scan_id = EXCLUDED.last_scan_id, updated_at = now()
                WHERE recommendation.account_id = EXCLUDED.account_id
                  AND recommendation.status IN ('open', 'in_progress')
                """)
                .param("a", run.accountId()).param("p", run.projectId()).param("key", r.key()).param("type", r.type())
                .param("target", r.target()).param("locale", r.locale()).param("priority", dec(r.priority(), 2))
                .param("label", r.label()).param("impact", lower(r.impact())).param("effort", lower(r.effort()))
                .param("confidence", lower(r.confidence())).param("low", dec(r.pointsLow(), 1))
                .param("high", dec(r.pointsHigh(), 1)).param("affected", r.affected()).param("evidence", r.evidence())
                .param("text", r.text()).param("scan", run.scanId())
                .update() > 0;
    }

    /**
     * Replaces template text and evidence with the agent's for a still-open recommendation of this
     * run's scan; rows already written by a model, or no longer open, are left alone.
     */
    public boolean writeText(Run run, String key, String text, String evidence) {
        return db.sql("""
                UPDATE recommendation SET text = CAST(:text AS jsonb), evidence = CAST(:evidence AS jsonb), updated_at = now()
                WHERE account_id = :a AND project_id = :p AND key = :key AND last_scan_id = :scan
                  AND status IN ('open', 'in_progress') AND text ->> 'source' = 'template'
                """)
                .param("text", text).param("evidence", evidence).param("a", run.accountId())
                .param("p", run.projectId()).param("key", key).param("scan", run.scanId()).update() > 0;
    }

    /** The interface language of the account's owner, for the agent's text (REQ-6). */
    public String ownerLocale(UUID accountId) {
        return db.sql("""
                SELECT u.interface_locale FROM account_member m JOIN app_user u ON u.id = m.user_id
                WHERE m.account_id = :a ORDER BY (m.role = 'owner') DESC, m.created_at LIMIT 1
                """)
                .param("a", accountId).query(String.class).optional().orElse("en");
    }

    /** Latest text of each prompt. */
    public Map<UUID, String> promptTexts(UUID accountId, Collection<UUID> promptIds) {
        Map<UUID, String> out = new HashMap<>();
        if (promptIds.isEmpty()) {
            return out;
        }
        db.sql("""
                SELECT DISTINCT ON (prompt_id) prompt_id, text FROM prompt_version
                WHERE account_id = :a AND prompt_id = ANY(CAST(:ids AS uuid[]))
                ORDER BY prompt_id, version DESC
                """)
                .param("a", accountId).param("ids", promptIds.toArray(UUID[]::new))
                .query((rs, i) -> Map.entry(rs.getObject(1, UUID.class), rs.getString(2)))
                .list().forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    /** Cost record of an agent call (REQ-10). */
    public record Call(String purpose, String locale, String requestedModel, String model, long inputTokens,
                       long outputTokens, BigDecimal costChf, String priceVersion, long latencyMs, String outcome) {
    }

    public void recordCall(Run run, Call c) {
        db.sql("""
                INSERT INTO recommendation_llm_call (account_id, project_id, run_id, purpose, locale, requested_model,
                    model, input_tokens, output_tokens, cost_chf, price_version, latency_ms, outcome)
                VALUES (:a, :p, :run, :purpose, :locale, :requested, :model, :in, :out, :cost, :pv, :lat, :outcome)
                """)
                .param("a", run.accountId()).param("p", run.projectId()).param("run", run.id())
                .param("purpose", c.purpose()).param("locale", c.locale()).param("requested", c.requestedModel())
                .param("model", c.model()).param("in", Math.toIntExact(c.inputTokens()))
                .param("out", Math.toIntExact(c.outputTokens())).param("cost", c.costChf() == null ? BigDecimal.ZERO : c.costChf())
                .param("pv", c.priceVersion()).param("lat", Math.toIntExact(Math.min(c.latencyMs(), Integer.MAX_VALUE)))
                .param("outcome", c.outcome()).update();
    }

    /** Cost record of a translation call, which belongs to no run (REQ-10). */
    public void recordTranslation(UUID accountId, UUID projectId, Call c) {
        recordCall(new Run(null, accountId, projectId, null, 0), c);
    }

    /** The stored text of a recommendation, as JSON. */
    public Optional<String> text(UUID accountId, UUID id) {
        return db.sql("SELECT text::text FROM recommendation WHERE account_id = :a AND id = :id")
                .param("a", accountId).param("id", id).query(String.class).optional();
    }

    /**
     * Caches a translation under {@code text.locales.<locale>} (REQ-9). Only model text is translated, and
     * an existing entry is never overwritten, so a concurrent translation or a newer write wins.
     */
    public boolean addTranslation(UUID accountId, UUID id, String locale, String body) {
        return db.sql("""
                UPDATE recommendation SET text = jsonb_set(text, ARRAY['locales', CAST(:locale AS text)], CAST(:body AS jsonb))
                WHERE account_id = :a AND id = :id AND text ->> 'source' = 'model' AND (text -> 'locales' -> CAST(:locale AS text)) IS NULL
                """)
                .param("locale", locale).param("body", body).param("a", accountId).param("id", id).update() > 0;
    }

    /** Marks a finished run whose agent call failed, so the failure is visible next to the run (REQ-8). */
    public void note(Run run, String reason) {
        db.sql("UPDATE recommendation_run SET reason = :r WHERE id = :id AND account_id = :a")
                .param("r", reason).param("id", run.id()).param("a", run.accountId()).update();
    }

    /** A done recommendation waiting for its verification (REQ-14). */
    /** A done recommendation; {@code check} is the web audit check of a {@code technical} one, else null. */
    public record Done(UUID id, String affected, int hits0, int n0, OffsetDateTime doneAt, String type, String check) {
    }

    public List<Done> awaitingVerification(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT id, affected::text, (baseline ->> 'hits')::int, (baseline ->> 'n')::int, done_at,
                       type, target ->> 'check'
                FROM recommendation
                WHERE account_id = :a AND project_id = :p AND status = 'done' AND baseline IS NOT NULL
                """).param("a", accountId).param("p", projectId)
                .query((rs, i) -> new Done(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getInt(4),
                        rs.getObject(5, OffsetDateTime.class), rs.getString(6), rs.getString(7)))
                .list();
    }

    /** A done web audit: its id and checks JSON. */
    public record Audit(UUID id, String checks) {
    }

    /** The project's first done web audit that started after {@code since} (web-audit REQ-9 verification). */
    public Optional<Audit> auditStartedAfter(UUID accountId, UUID projectId, OffsetDateTime since) {
        return db.sql("""
                SELECT id, checks::text FROM web_audit
                WHERE account_id = :a AND project_id = :p AND status = 'done' AND created_at > :since
                ORDER BY finished_at, id
                LIMIT 1
                """).param("a", accountId).param("p", projectId).param("since", since)
                .query((rs, i) -> new Audit(rs.getObject(1, UUID.class), rs.getString(2))).optional();
    }

    /** The project's analysed scans started after {@code since}, oldest first, at most {@code limit}. */
    public List<UUID> scansStartedAfter(UUID accountId, UUID projectId, OffsetDateTime since, int limit) {
        return db.sql("""
                SELECT id FROM scan
                WHERE account_id = :a AND project_id = :p AND scope = 'full' AND analysed_at IS NOT NULL
                  AND status IN ('completed', 'partial') AND coalesce(started_at, created_at) > :since
                ORDER BY finished_at, id
                LIMIT :limit
                """).param("a", accountId).param("p", projectId).param("since", since).param("limit", limit)
                .query(UUID.class).list();
    }

    /**
     * Stores a verification result; {@code status} is the decided status, or {@code done} while
     * waiting for more answers. Only a recommendation still {@code done} changes.
     */
    public void verification(UUID accountId, UUID id, String status, String verification) {
        db.sql("""
                UPDATE recommendation SET status = :st, verification = CAST(:v AS jsonb), updated_at = now(),
                    status_changed_at = CASE WHEN :st = status THEN status_changed_at ELSE now() END
                WHERE account_id = :a AND id = :id AND status = 'done'
                """).param("st", status).param("v", verification).param("a", accountId).param("id", id).update();
    }

    private static BigDecimal dec(double v, int scale) {
        return BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP);
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
