package com.geomaster.core.score;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The rolling window a snapshot is computed over (geo-score Definitions): the latest analysed scans
 * of a project, up to 4, ending at {@link #endScanId()}, oldest first.
 */
public record ScoreWindow(UUID accountId, UUID projectId, UUID endScanId, List<Scan> scans) {

    public static final int SIZE = 4;

    /**
     * One scan of the window with the versions its answers were produced and analysed with (NFR-13).
     * Engine models are null for engines the scan did not run.
     */
    public record Scan(UUID scanId, Instant finishedAt, String status, String extractorVersion,
                       String resolverVersion, String openaiModel, String geminiModel, String claudeModel) {
    }

    public ScoreWindow {
        scans = List.copyOf(scans);
        if (scans.isEmpty() || scans.size() > SIZE || !scans.getLast().scanId().equals(endScanId)) {
            throw new IllegalArgumentException("a window holds 1-4 scans and ends at its end scan");
        }
    }

    public UUID[] scanIds() {
        return scans.stream().map(Scan::scanId).toArray(UUID[]::new);
    }
}
