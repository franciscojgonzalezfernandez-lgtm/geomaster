package com.geomaster.core.scan;

import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.extraction.Extractor;
import com.geomaster.core.providers.Engine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Reopens finished scans whose answers or extractions failed, so a provider that ran out of credits
 * or went down for a while does not leave a report incomplete (scan-engine REQ-19..REQ-21).
 *
 * <p>Reopening puts failed units back to {@code pending} with fresh attempts (enabled engines only,
 * so a scan never waits on an engine nobody serves), failed extractions of its done answers back to
 * {@code queued}, and undoes the scan's analysis: extraction cost is taken back out of the scan's cost
 * (the analyser adds it again), its own snapshot and recommendation run are deleted so both are
 * rebuilt. The usual pipeline then finishes the work: the last unit closes the scan, the analyser
 * re-analyses it, the score and recommendation sweeps follow.
 *
 * <p>Each scan is reopened in its own transaction under a {@code FOR UPDATE SKIP LOCKED} row lock, and
 * the state is checked again under that lock, so concurrent sweeps and a manual retry never reopen the
 * same scan twice. Background code: every query takes the scan's account explicitly (NFR-05).
 *
 * <p>Answers that failed because our provider account had no credit ({@code fail_kind =
 * 'provider_credit'}) follow their own rule (REQ-22): retrying them on the schedule above would fail
 * the same way and use the scan's repairs up. They are reopened once the engine has answered anything
 * after they failed, which proves the credit is back, or once a day as a probe, and neither count
 * towards the cap nor are held by it.
 */
@Component
public class ScanRepairer {

    private static final Logger log = LoggerFactory.getLogger(ScanRepairer.class);

    /** Only recent scans are repaired: an older report has been read and superseded. */
    public static final int MAX_AGE_DAYS = 7;
    /** Spacing of automatic repairs after the scan last finished; its length caps them (REQ-19). */
    public static final List<Duration> SPACING = List.of(
            Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6), Duration.ofHours(24));
    static final int BATCH = 20;
    /**
     * REQ-22: unit {@code u} failed for lack of provider credit and either its engine has answered
     * since (the credit is back) or a day has passed (one probe a day finds a top-up nobody else used).
     */
    private static final String CREDIT_IS_BACK = """
             u.fail_kind = 'provider_credit'
             AND (u.finished_at <= now() - interval '24 hours'
                  OR EXISTS (SELECT 1 FROM llm_call c WHERE c.engine = u.engine AND c.created_at > u.finished_at))
            """;

    /** What a reopen did; {@code units} and {@code extractions} are the counts put back in their queues. */
    public record Reopened(int units, int extractions) {
        boolean any() {
            return units + extractions > 0;
        }
    }

    private record Candidate(UUID scan, UUID account) {}

    private final JdbcClient db;
    private final ScanWorker worker;
    private final ObjectProvider<Extractor> extractor;
    private final TransactionTemplate tx;
    private final WorkSignal signal;

    public ScanRepairer(JdbcClient db, ScanWorker worker, ObjectProvider<Extractor> extractor,
                        PlatformTransactionManager txManager, WorkSignal signal) {
        this.signal = signal;
        this.db = db;
        this.worker = worker;
        this.extractor = extractor;
        this.tx = new TransactionTemplate(txManager);
    }

    /** One automatic pass (REQ-19); returns how many scans were reopened. */
    public int repairDue() {
        String[] engines = engines();
        String version = extractorVersion();
        int n = 0;
        for (Candidate c : due(engines, version)) {
            try {
                Reopened r = tx.execute(st -> reopen(c.scan(), c.account(), engines, version, true));
                if (r != null && r.any()) {
                    log.info("Scan {} reopened: {} answers and {} extractions to retry", c.scan(), r.units(), r.extractions());
                    wake(r, engines);
                    n++;
                }
            } catch (RuntimeException e) {
                log.warn("Repair of scan {} failed: {}", c.scan(), e.toString());
            }
        }
        return n;
    }

    /**
     * Manual retry (REQ-20): reopen now, without spacing or cap. The caller has checked that the scan
     * belongs to {@code accountId}.
     *
     * @throws ScanRefusedException {@code ALREADY_ACTIVE} or {@code NOTHING_TO_RETRY}
     */
    public Reopened retryNow(UUID scanId, UUID accountId) {
        String[] engines = engines();
        String version = extractorVersion();
        Reopened r = tx.execute(st -> {
            Boolean busy = db.sql("""
                    SELECT EXISTS (SELECT 1 FROM scan o JOIN scan s ON s.project_id = o.project_id
                                   WHERE s.id = :s AND s.account_id = :a AND o.status IN ('queued', 'running'))
                    """).param("s", scanId).param("a", accountId).query(Boolean.class).single();
            if (Boolean.TRUE.equals(busy)) {
                throw new ScanRefusedException(ScanRefusedException.Reason.ALREADY_ACTIVE, "a scan of this project is active");
            }
            return reopen(scanId, accountId, engines, version, false);
        });
        if (r == null || !r.any()) {
            throw new ScanRefusedException(ScanRefusedException.Reason.NOTHING_TO_RETRY, "nothing to retry in this scan");
        }
        log.info("Scan {} reopened by its user: {} answers and {} extractions to retry", scanId, r.units(), r.extractions());
        wake(r, engines);
        return r;
    }

    /** Reopened work starts now, not when the idle pollers next look (idle-database REQ-4). */
    private void wake(Reopened r, String[] engines) {
        if (r.units() > 0) {
            for (String e : engines) {
                signal.wake(WorkSignal.scan(e));
            }
        }
        signal.wake(WorkSignal.EXTRACTION); // the reopened scan is analysed again
    }

    private List<Candidate> due(String[] engines, String version) {
        // Spacing per repair already done: 30 min, 2 h, 6 h, 24 h after the scan last finished.
        String spacing = SPACING.stream().map(d -> String.valueOf(d.toSeconds()))
                .reduce((a, b) -> a + "," + b).orElseThrow();
        return db.sql("""
                SELECT s.id, s.account_id FROM scan s
                WHERE s.status IN ('completed', 'partial', 'failed')
                  AND s.finished_at IS NOT NULL
                  AND s.created_at > now() - make_interval(days => :days)
                  AND NOT EXISTS (SELECT 1 FROM scan o WHERE o.project_id = s.project_id
                                  AND o.status IN ('queued', 'running'))
                  AND ((s.repair_attempts < :max
                        AND s.finished_at <= now() - make_interval(secs => (CAST(:spacing AS int[]))[s.repair_attempts + 1])
                        AND (EXISTS (SELECT 1 FROM scan_unit u
                                     WHERE u.scan_id = s.id AND u.status = 'failed' AND u.fail_kind IS NULL
                                       AND u.engine = ANY(CAST(:engines AS text[])))
                             OR EXISTS (SELECT 1 FROM scan_unit u
                                        JOIN answer_extraction e ON e.llm_call_id = u.llm_call_id
                                                                AND e.extractor_version = :version
                                        WHERE u.scan_id = s.id AND u.status = 'done' AND e.status = 'failed')))
                       OR EXISTS (SELECT 1 FROM scan_unit u
                                  WHERE u.scan_id = s.id AND u.status = 'failed'
                                    AND u.engine = ANY(CAST(:engines AS text[])) AND""" + CREDIT_IS_BACK + """
                                  ))
                ORDER BY s.finished_at
                LIMIT :batch
                """)
                .param("days", MAX_AGE_DAYS).param("max", SPACING.size())
                .param("spacing", "{" + spacing + "}")
                .param("engines", engines).param("version", version).param("batch", BATCH)
                .query((rs, i) -> new Candidate(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .list();
    }

    /** Runs in the caller's transaction; an empty {@link Reopened} when the scan is locked, open or clean. */
    private Reopened reopen(UUID scanId, UUID accountId, String[] engines, String version, boolean automatic) {
        record Locked(boolean analysed, int repairs) {}
        Locked locked = db.sql("""
                SELECT analysed_at IS NOT NULL, repair_attempts FROM scan
                WHERE id = :s AND account_id = :a AND status IN ('completed', 'partial', 'failed')
                  AND finished_at IS NOT NULL
                FOR UPDATE SKIP LOCKED
                """)
                .param("s", scanId).param("a", accountId)
                .query((rs, i) -> new Locked(rs.getBoolean(1), rs.getInt(2))).optional().orElse(null);
        if (locked == null) {
            return new Reopened(0, 0);
        }
        boolean analysed = locked.analysed();
        // A manual retry takes everything; an automatic one takes ordinary failures while the cap
        // allows, and out-of-credit ones only once their engine answers again (REQ-22).
        boolean ordinary = !automatic || locked.repairs() < SPACING.size();
        List<String> kinds = db.sql("""
                UPDATE scan_unit u
                SET status = 'pending', attempts = 0, next_attempt_at = now(), locked_until = NULL, finished_at = NULL,
                    fail_kind = NULL
                FROM scan_unit prev
                WHERE prev.id = u.id
                  AND u.scan_id = :s AND u.account_id = :a AND u.status = 'failed'
                  AND u.engine = ANY(CAST(:engines AS text[]))
                  AND (NOT :automatic
                       OR (u.fail_kind IS NULL AND :ordinary)
                       OR (""" + CREDIT_IS_BACK + """
                       ))
                RETURNING coalesce(prev.fail_kind, '')
                """)
                .param("s", scanId).param("a", accountId).param("engines", engines)
                .param("automatic", automatic).param("ordinary", ordinary)
                .query(String.class).list();
        int units = kinds.size();
        boolean countsAsRepair = automatic && ordinary;
        // Extractions hang off the shared answer cache: a retried one also serves other scans sharing it.
        int extractions = version == null || !ordinary ? 0 : db.sql("""
                UPDATE answer_extraction e
                SET status = 'queued', status_reason = NULL, attempts = 0, next_attempt_at = now(), locked_until = NULL
                FROM scan_unit u
                WHERE u.scan_id = :s AND u.account_id = :a AND u.status = 'done'
                  AND e.llm_call_id = u.llm_call_id AND e.extractor_version = :version AND e.status = 'failed'
                """)
                .param("s", scanId).param("a", accountId).param("version", version).update();
        if (units + extractions == 0) {
            return new Reopened(0, 0);
        }
        if (analysed) {
            // The analyser adds the extraction cost again when it re-analyses (REQ-21).
            db.sql("""
                    UPDATE scan
                    SET cost_chf = greatest(cost_chf - extraction_cost_chf, 0), extraction_cost_chf = 0,
                        analysed_at = NULL, answers_extracted = 0, extractions_failed = 0, grounding_rejections = 0
                    WHERE id = :s AND account_id = :a
                    """).param("s", scanId).param("a", accountId).update();
            db.sql("DELETE FROM score_snapshot WHERE scan_id = :s AND account_id = :a")
                    .param("s", scanId).param("a", accountId).update();
            db.sql("DELETE FROM recommendation_run WHERE scan_id = :s AND account_id = :a")
                    .param("s", scanId).param("a", accountId).update();
        }
        db.sql("""
                UPDATE scan
                SET repair_attempts = repair_attempts + CASE WHEN :counts THEN 1 ELSE 0 END,
                    last_repair_at = now(),
                    status = CASE WHEN :units > 0 THEN 'running' ELSE status END,
                    status_reason = CASE WHEN :units > 0 THEN NULL ELSE status_reason END,
                    finished_at = CASE WHEN :units > 0 THEN NULL ELSE finished_at END,
                    units_failed = units_failed - :units
                WHERE id = :s AND account_id = :a
                """)
                .param("counts", countsAsRepair && (extractions > 0 || kinds.contains("")))
                .param("units", units).param("s", scanId).param("a", accountId)
                .update();
        return new Reopened(units, extractions);
    }

    private String[] engines() {
        return worker.engines().stream().map(Engine::id).toArray(String[]::new);
    }

    private String extractorVersion() {
        Extractor x = extractor.getIfAvailable();
        return x == null ? null : x.version().version();
    }
}
