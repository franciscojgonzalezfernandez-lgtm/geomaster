package com.geomaster.core.scan;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A scan as its account sees it (REQ-17): status, progress per engine and cost. {@code scope} is {@code full}
 * or {@code key}, the second weekly measurement of the key prompts (REQ-25).
 */
public record ScanView(
        UUID id,
        UUID projectId,
        String status,
        String statusReason,
        String trigger,
        String scope,
        int samples,
        int unitsTotal,
        int unitsDone,
        int unitsFailed,
        BigDecimal costChf,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        String retry,
        List<EngineProgress> engines) {

    /**
     * What happens to a finished scan's failed answers (REQ-22): {@code none} (nothing failed, or the
     * scan is still open), {@code scheduled} (an automatic retry is due), {@code waiting_for_provider}
     * (they wait for an engine that is unavailable on our side), {@code stopped} (no automatic retry
     * will run; the user can still retry by hand).
     */
    public static final List<String> RETRY_STATES = List.of("none", "scheduled", "waiting_for_provider", "stopped");

    /** Progress of one engine; {@code model} is the one the scan was planned with. */
    public record EngineProgress(String engine, String model, int total, int done, int failed, int cacheHits) {}
}
