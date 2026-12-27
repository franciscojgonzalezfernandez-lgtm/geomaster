package com.geomaster.core.score;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Finds the rolling window of a scan (geo-score Definitions, REQ-1): the latest 4 analysed scans of
 * its project ({@code completed} or {@code partial}) that finished no later than it. Runs in the
 * background as well as in requests, so every query takes the account explicitly (NFR-05).
 */
@Repository
public class WindowLoader {

    private final JdbcClient db;

    public WindowLoader(JdbcClient db) {
        this.db = db;
    }

    /** The window ending at {@code endScanId}; empty when that scan is not an analysed scan of the account. */
    public Optional<ScoreWindow> endingAt(UUID accountId, UUID endScanId) {
        record Row(UUID projectId, ScoreWindow.Scan scan) {}
        List<Row> rows = db.sql("""
                SELECT e.project_id, s.id, s.finished_at, s.status,
                       s.versions -> 'extractor' ->> 'version' AS extractor,
                       s.versions ->> 'resolver' AS resolver,
                       s.versions -> 'engines' -> 'openai' ->> 'model' AS openai,
                       s.versions -> 'engines' -> 'gemini' ->> 'model' AS gemini,
                       s.versions -> 'engines' -> 'claude' ->> 'model' AS claude
                FROM scan e
                JOIN scan s ON s.project_id = e.project_id AND s.account_id = e.account_id
                WHERE e.id = :end AND e.account_id = :a AND e.scope = 'full' AND s.scope = 'full'
                  AND e.analysed_at IS NOT NULL AND e.status IN ('completed', 'partial')
                  AND s.analysed_at IS NOT NULL AND s.status IN ('completed', 'partial')
                  AND (s.finished_at, s.id) <= (e.finished_at, e.id)
                ORDER BY s.finished_at DESC, s.id DESC
                LIMIT :size
                """)
                .param("end", endScanId).param("a", accountId).param("size", ScoreWindow.SIZE)
                .query((rs, i) -> new Row(rs.getObject("project_id", UUID.class), new ScoreWindow.Scan(
                        rs.getObject("id", UUID.class), toInstant(rs.getObject("finished_at", OffsetDateTime.class)),
                        rs.getString("status"), rs.getString("extractor"), rs.getString("resolver"),
                        rs.getString("openai"), rs.getString("gemini"), rs.getString("claude"))))
                .list();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        List<ScoreWindow.Scan> scans = new ArrayList<>(rows.stream().map(Row::scan).toList());
        Collections.reverse(scans); // oldest first
        return Optional.of(new ScoreWindow(accountId, rows.getFirst().projectId(), endScanId, scans));
    }

    /** The project's latest analysed scan, the end of its current window. */
    public Optional<UUID> latestAnalysedScan(UUID accountId, UUID projectId) {
        return db.sql("""
                SELECT id FROM scan
                WHERE account_id = :a AND project_id = :p AND scope = 'full'
                  AND analysed_at IS NOT NULL AND status IN ('completed', 'partial')
                ORDER BY finished_at DESC, id DESC
                LIMIT 1
                """)
                .param("a", accountId).param("p", projectId)
                .query(UUID.class).optional();
    }

    /**
     * The analysed key runs since the window's first scan, oldest first (scan-engine REQ-27). They only add
     * to the figures of single prompts, never to a score, so they are kept apart from the window (REQ-26).
     */
    public List<UUID> keyRuns(ScoreWindow w) {
        return db.sql("""
                SELECT id FROM scan
                WHERE account_id = :a AND project_id = :p AND scope = 'key'
                  AND analysed_at IS NOT NULL AND status IN ('completed', 'partial')
                  AND finished_at >= (SELECT finished_at FROM scan WHERE id = :first AND account_id = :a)
                ORDER BY finished_at, id
                """)
                .param("a", w.accountId()).param("p", w.projectId()).param("first", w.scans().getFirst().scanId())
                .query(UUID.class).list();
    }

    /** The window's scans plus its key runs: what the figures of one prompt rest on (REQ-27). */
    public UUID[] withKeyRuns(ScoreWindow w) {
        List<UUID> ids = new ArrayList<>(List.of(w.scanIds()));
        ids.addAll(keyRuns(w));
        return ids.toArray(UUID[]::new);
    }

    private static Instant toInstant(OffsetDateTime t) {
        return t == null ? null : t.toInstant();
    }
}
