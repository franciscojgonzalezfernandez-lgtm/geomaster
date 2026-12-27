package com.geomaster.core.notifications;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * The notification outbox (notifications REQ-1, REQ-4, REQ-9, REQ-10). Background code: no tenant
 * scope, so every join carries the account explicitly (NFR-05).
 */
public class NotificationRepository {

    /** A claimed notification; {@code attempt} starts at 1 and guards the outcome against a lost lease. */
    public record Claimed(UUID id, int attempt) {
    }

    private final JdbcClient db;

    public NotificationRepository(JdbcClient db) {
        this.db = db;
    }

    /**
     * Tell every member about scans that are ready to read: analysed, scored, and with their
     * recommendations generated or 30 minutes gone (a run that fails or never comes must not hold the
     * email back). The unique key keeps a repaired scan from being announced again (REQ-1).
     */
    public int enqueueFinished() {
        return db.sql("""
                INSERT INTO notification (account_id, user_id, project_id, scan_id, kind, dedupe_key)
                SELECT s.account_id, m.user_id, s.project_id, s.id, 'scan_finished', 'scan_finished:' || s.id
                FROM scan s
                JOIN project p ON p.id = s.project_id AND p.account_id = s.account_id AND p.status = 'active'
                JOIN account_member m ON m.account_id = s.account_id
                LEFT JOIN notification_preference np ON np.user_id = m.user_id
                WHERE s.scope = 'full' AND s.status IN ('completed', 'partial') AND s.analysed_at IS NOT NULL
                  AND s.finished_at > now() - interval '24 hours'
                  AND coalesce(np.scan_emails, true)
                  AND EXISTS (SELECT 1 FROM score_snapshot ss WHERE ss.scan_id = s.id AND ss.account_id = s.account_id)
                  AND (s.analysed_at < now() - interval '30 minutes'
                       OR EXISTS (SELECT 1 FROM recommendation_run r
                                  WHERE r.scan_id = s.id AND r.account_id = s.account_id
                                    AND r.status IN ('done', 'skipped')))
                ON CONFLICT (user_id, dedupe_key) DO NOTHING
                """).update();
    }

    /**
     * Tell every member that a project gets no answers: a scan created over 3 hours ago failed and none
     * since worked. Failed projects are scanned again every hour, so the limit is per project and week, not
     * per scan (REQ-4).
     */
    public int enqueueFailed() {
        return db.sql("""
                INSERT INTO notification (account_id, user_id, project_id, scan_id, kind, dedupe_key)
                SELECT f.account_id, m.user_id, f.project_id, f.id, 'scan_failed', 'scan_failed:' || f.id
                FROM (SELECT DISTINCT ON (s.project_id) s.id, s.account_id, s.project_id
                      FROM scan s
                      WHERE s.scope = 'full' AND s.status = 'failed' AND s.created_at < now() - interval '3 hours'
                        AND s.finished_at > now() - interval '24 hours'
                        AND NOT EXISTS (SELECT 1 FROM scan ok
                                        WHERE ok.project_id = s.project_id AND ok.account_id = s.account_id
                                          AND ok.status IN ('completed', 'partial') AND ok.created_at > s.created_at)
                      ORDER BY s.project_id, s.created_at DESC, s.id) f
                JOIN project p ON p.id = f.project_id AND p.account_id = f.account_id AND p.status = 'active'
                JOIN account_member m ON m.account_id = f.account_id
                LEFT JOIN notification_preference np ON np.user_id = m.user_id
                WHERE coalesce(np.scan_emails, true)
                  AND NOT EXISTS (SELECT 1 FROM notification n
                                  WHERE n.user_id = m.user_id AND n.project_id = f.project_id
                                    AND n.kind = 'scan_failed' AND n.created_at > now() - interval '7 days')
                ON CONFLICT (user_id, dedupe_key) DO NOTHING
                """).update();
    }

    /**
     * Mondays from 7:00 in Zurich, one summary per ISO week for accounts that follow two or more active
     * projects, if any of them got a new score in the last 7 days (REQ-5). A single project's scan emails already say it all.
     */
    public int enqueueWeekly(Instant now) {
        return db.sql("""
                INSERT INTO notification (account_id, user_id, kind, dedupe_key)
                SELECT a.id, m.user_id, 'weekly_summary', 'weekly_summary:' || a.id || ':' || to_char(t.local, 'IYYY-"W"IW')
                FROM (SELECT :now::timestamptz AS at, :now::timestamptz AT TIME ZONE 'Europe/Zurich' AS local) t
                CROSS JOIN account a
                JOIN account_member m ON m.account_id = a.id
                LEFT JOIN notification_preference np ON np.user_id = m.user_id
                WHERE extract(isodow FROM t.local) = 1 AND extract(hour FROM t.local) >= 7
                  AND coalesce(np.weekly_summary, true)
                  AND (SELECT count(*) FROM project p WHERE p.account_id = a.id AND p.status = 'active') >= 2
                  AND EXISTS (SELECT 1 FROM scan s
                              JOIN project p ON p.id = s.project_id AND p.account_id = s.account_id AND p.status = 'active'
                              JOIN score_snapshot ss ON ss.scan_id = s.id AND ss.account_id = s.account_id
                              WHERE s.account_id = a.id AND s.finished_at > t.at - interval '7 days')
                ON CONFLICT (user_id, dedupe_key) DO NOTHING
                """).param("now", now.atOffset(ZoneOffset.UTC)).update();
    }

    /** Give up on what is out of attempts or a day old: late news is worse than none (REQ-10). */
    public int expire(int maxAttempts) {
        return db.sql("""
                UPDATE notification
                SET status = 'failed', finished_at = now(), locked_until = NULL, last_error = coalesce(last_error, 'expired')
                WHERE (status = 'pending' OR (status = 'sending' AND locked_until < now()))
                  AND (attempts >= :max OR created_at < now() - interval '24 hours')
                """).param("max", maxAttempts).update();
    }

    /** Everyone about to be written to needs an unsubscribe token; the row keeps every kind on (REQ-8). */
    public void ensurePreferences() {
        db.sql("""
                INSERT INTO notification_preference (user_id)
                SELECT DISTINCT user_id FROM notification WHERE status IN ('pending', 'sending')
                ON CONFLICT (user_id) DO NOTHING
                """).update();
    }

    /** Claim due notifications under a lease; an expired lease is claimed again (ADR-0004). */
    public List<Claimed> claim(int limit, Duration lease) {
        return db.sql("""
                UPDATE notification n
                SET status = 'sending', attempts = n.attempts + 1, locked_until = now() + make_interval(secs => :lease)
                WHERE n.id IN (SELECT id FROM notification
                               WHERE (status = 'pending' AND next_attempt_at <= now())
                                  OR (status = 'sending' AND locked_until < now())
                               ORDER BY next_attempt_at, id
                               LIMIT :limit FOR UPDATE SKIP LOCKED)
                RETURNING n.id, n.attempts
                """).param("lease", lease.toSeconds()).param("limit", limit)
                .query((rs, i) -> new Claimed(rs.getObject(1, UUID.class), rs.getInt(2))).list();
    }

    /** Close a claimed notification as {@code sent}, {@code skipped} or {@code failed}; false when the lease was lost. */
    public boolean finish(Claimed c, String status, String error) {
        return db.sql("""
                UPDATE notification
                SET status = :status, finished_at = now(), locked_until = NULL, last_error = :error
                WHERE id = :id AND status = 'sending' AND attempts = :attempt
                """).param("status", status).param("error", error).param("id", c.id()).param("attempt", c.attempt())
                .update() > 0;
    }

    /** Put a claimed notification back to be tried after {@code wait}; false when the lease was lost. */
    public boolean retryLater(Claimed c, String error, Duration wait) {
        return db.sql("""
                UPDATE notification
                SET status = 'pending', locked_until = NULL, last_error = :error,
                    next_attempt_at = now() + make_interval(secs => :wait)
                WHERE id = :id AND status = 'sending' AND attempts = :attempt
                """).param("error", error).param("wait", wait.toSeconds()).param("id", c.id()).param("attempt", c.attempt())
                .update() > 0;
    }
}
