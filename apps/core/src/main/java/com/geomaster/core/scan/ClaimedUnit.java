package com.geomaster.core.scan;

import com.geomaster.core.providers.Engine;

import java.util.UUID;

/**
 * A unit a worker owns until its lease expires. {@code attempt} is the fencing token: a late
 * worker whose lease was reclaimed can no longer write this unit's result. {@code sample} is 1..n
 * within the scan (the first scan plans 2, REQ-4) and is part of the cache key.
 */
public record ClaimedUnit(
        UUID id,
        UUID accountId,
        UUID scanId,
        Engine engine,
        String locale,
        int sample,
        int attempt,
        String promptText,
        String country,
        String region) {}
