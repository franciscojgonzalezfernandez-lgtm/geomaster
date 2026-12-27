package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Writes GEO Score snapshots and finds the scans that need one (geo-score REQ-1, REQ-9, REQ-10).
 * Runs in the background, so every query takes the account explicitly (NFR-05).
 */
@Repository
public class ScoreSnapshotRepository {

    /** A scan to compute a snapshot for. */
    public record ScanRef(UUID scanId, UUID accountId) {
    }

    private final JdbcClient db;

    public ScoreSnapshotRepository(JdbcClient db) {
        this.db = db;
    }

    /** The latest successful web audit of a project, used as the technical axis (web-audit REQ-8). */
    public record Technical(UUID auditId, String version, double score) {
    }

    /**
     * Analysed scans without a snapshot for this formula (with or without T), oldest first. A formula
     * bump therefore recomputes every scan lazily, and an invalidated window is picked up again. A
     * project's latest scan is also picked up again when its snapshot has no T and the project now has a
     * successful web audit (web-audit REQ-8): older snapshots keep what was known when they were taken.
     */
    public List<ScanRef> pending(Weights weights, int limit) {
        return db.sql("""
                SELECT s.id, s.account_id FROM scan s
                WHERE s.scope = 'full' AND s.analysed_at IS NOT NULL AND s.status IN ('completed', 'partial')
                  AND (NOT EXISTS (SELECT 1 FROM score_snapshot ss
                                   WHERE ss.scan_id = s.id AND ss.formula_version IN (:with, :without))
                       OR (EXISTS (SELECT 1 FROM score_snapshot ss
                                   WHERE ss.scan_id = s.id AND ss.formula_version = :without)
                           AND EXISTS (SELECT 1 FROM web_audit wa
                                       WHERE wa.project_id = s.project_id AND wa.account_id = s.account_id
                                         AND wa.status = 'done')
                           AND NOT EXISTS (SELECT 1 FROM scan later
                                           WHERE later.project_id = s.project_id AND later.account_id = s.account_id
                                             AND later.scope = 'full'
                                             AND later.analysed_at IS NOT NULL AND later.status IN ('completed', 'partial')
                                             AND (later.finished_at, later.id) > (s.finished_at, s.id))))
                ORDER BY s.finished_at, s.id
                LIMIT :limit
                """)
                .param("with", weights.versionFor(true)).param("without", weights.versionFor(false)).param("limit", limit)
                .query((rs, i) -> new ScanRef(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .list();
    }

    /** The project's latest done web audit, if any. */
    public Optional<Technical> technical(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT id, version, score FROM web_audit
                WHERE account_id = :a AND project_id = :p AND status = 'done'
                ORDER BY finished_at DESC, id
                LIMIT 1
                """).param("a", accountId).param("p", projectId)
                .query((rs, i) -> new Technical(rs.getObject(1, UUID.class), rs.getString(2), rs.getDouble(3)))
                .optional();
    }

    /** Lock the scan row for this transaction; false when another instance holds it. */
    public boolean lock(ScanRef s) {
        return db.sql("SELECT 1 FROM scan WHERE id = :s AND account_id = :a FOR UPDATE SKIP LOCKED")
                .param("s", s.scanId()).param("a", s.accountId()).query(Integer.class).optional().isPresent();
    }

    /**
     * Replace the scan's snapshot for this formula with {@code r} (REQ-10): the previous one, with or
     * without T, and its child rows are deleted first, in the caller's transaction.
     */
    public void replace(ScoreWindow w, Weights weights, ScoreResult r, int answersWithoutData, String versionsJson) {
        db.sql("""
                DELETE FROM score_snapshot
                WHERE scan_id = :s AND account_id = :a AND formula_version IN (:with, :without)
                """)
                .param("s", w.endScanId()).param("a", w.accountId())
                .param("with", weights.versionFor(true)).param("without", weights.versionFor(false)).update();

        Estimate p = r.axis(Axis.PRESENCE).estimate();
        Estimate rr = r.axis(Axis.PROMINENCE).estimate();
        Estimate v = r.axis(Axis.SHARE_OF_VOICE).estimate();
        Estimate a = r.axis(Axis.AUTHORITY).estimate();
        Estimate t = r.axis(Axis.TECHNICAL).estimate();
        UUID id = db.sql("""
                INSERT INTO score_snapshot (account_id, project_id, scan_id, formula_version, window_scan_ids, answers,
                    answers_without_data, score, score_low, score_high, score_n, p, p_low, p_high, p_n,
                    r, r_low, r_high, r_n, v, v_low, v_high, v_n, a, a_low, a_high, a_n, t,
                    untracked_mentions, versions, seed)
                VALUES (:a, :p, :s, :fv, CAST(:ids AS uuid[]), :answers, :without,
                    :sc_v, :sc_l, :sc_h, :sc_n, :p_v, :p_l, :p_h, :p_n, :r_v, :r_l, :r_h, :r_n,
                    :v_v, :v_l, :v_h, :v_n, :a_v, :a_l, :a_h, :a_n, :t, :untracked, CAST(:versions AS jsonb), :seed)
                RETURNING id
                """)
                .param("a", w.accountId()).param("p", w.projectId()).param("s", w.endScanId())
                .param("fv", r.formulaVersion()).param("ids", w.scanIds()).param("answers", r.answers())
                .param("without", answersWithoutData)
                .params(estimate("sc", r.score())).params(estimate("p", p)).params(estimate("r", rr))
                .params(estimate("v", v)).params(estimate("a", a))
                .param("t", dec(t.value()))
                .param("untracked", r.untrackedMentions()).param("versions", versionsJson).param("seed", r.seed())
                .query(UUID.class).single();

        for (ScoreResult.EngineResult e : r.engines()) {
            db.sql("""
                    INSERT INTO score_snapshot_engine (snapshot_id, account_id, engine, model, answers, hits, presence, low, high)
                    VALUES (:id, :a, :e, :m, :answers, :hits, :v, :l, :h)
                    """)
                    .param("id", id).param("a", w.accountId()).param("e", e.engine()).param("m", model(w, e.engine()))
                    .param("answers", e.answers()).param("hits", e.hits())
                    .param("v", dec(e.presence().value())).param("l", dec(e.presence().low())).param("h", dec(e.presence().high()))
                    .update();
        }
        for (ScoreResult.BrandShare b : r.brands()) {
            db.sql("""
                    INSERT INTO score_snapshot_brand (snapshot_id, account_id, brand_id, mentions, share, low, high)
                    VALUES (:id, :a, :b, :m, :v, :l, :h)
                    """)
                    .param("id", id).param("a", w.accountId()).param("b", b.brandId()).param("m", b.mentions())
                    .param("v", dec(b.share().value())).param("l", dec(b.share().low())).param("h", dec(b.share().high()))
                    .update();
        }
    }

    /**
     * Delete the snapshots whose window holds {@code scanId} (REQ-9), called in the transaction that
     * re-resolves that scan; the sweep then recomputes them. Returns how many were deleted.
     */
    public int invalidateWindowsContaining(UUID scanId, UUID accountId) {
        return db.sql("DELETE FROM score_snapshot WHERE account_id = :a AND window_scan_ids @> ARRAY[CAST(:s AS uuid)]")
                .param("a", accountId).param("s", scanId).update();
    }

    /** Named parameters {@code <prefix>_v/_l/_h/_n} for one estimate. */
    private static Map<String, Object> estimate(String prefix, Estimate e) {
        Map<String, Object> m = new HashMap<>();
        m.put(prefix + "_v", dec(e.value()));
        m.put(prefix + "_l", dec(e.low()));
        m.put(prefix + "_h", dec(e.high()));
        m.put(prefix + "_n", e.n());
        return m;
    }

    /** Percent rounded to two decimals, as stored in numeric(5,2); null stays null. */
    private static BigDecimal dec(Double d) {
        return d == null ? null : BigDecimal.valueOf(d).setScale(2, RoundingMode.HALF_UP);
    }

    private static String model(ScoreWindow w, String engine) {
        ScoreWindow.Scan end = w.scans().getLast();
        return switch (engine) {
            case "openai" -> end.openaiModel();
            case "gemini" -> end.geminiModel();
            case "claude" -> end.claudeModel();
            default -> null;
        };
    }
}
