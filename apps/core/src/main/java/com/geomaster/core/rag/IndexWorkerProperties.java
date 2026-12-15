package com.geomaster.core.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * {@code geomaster.rag.worker.*}: how the index queue is run (artifacts T4, ADR-0004).
 *
 * @param pollInterval  pause between drains of the queue
 * @param sweepInterval pause between looks for sites and scans to enqueue
 * @param batch         pages claimed per drain; pages of one project run one after the other
 * @param lease         a claimed page not finished by then is claimed again; must outlast a batch
 * @param maxAttempts   tries before a page stays {@code failed} until its next refresh
 * @param fetchTimeout  per request
 */
@ConfigurationProperties("geomaster.rag.worker")
public record IndexWorkerProperties(Duration pollInterval, Duration sweepInterval, Integer batch, Duration lease,
                                    Integer maxAttempts, Duration fetchTimeout) {

    public IndexWorkerProperties {
        pollInterval = pollInterval == null ? Duration.ofSeconds(10) : pollInterval;
        sweepInterval = sweepInterval == null ? Duration.ofMinutes(10) : sweepInterval;
        batch = batch == null ? 10 : batch;
        lease = lease == null ? Duration.ofMinutes(30) : lease;
        maxAttempts = maxAttempts == null ? 3 : maxAttempts;
        fetchTimeout = fetchTimeout == null ? Duration.ofSeconds(10) : fetchTimeout;
        if (batch < 1 || maxAttempts < 1 || !pollInterval.isPositive() || !sweepInterval.isPositive()
                || !lease.isPositive() || !fetchTimeout.isPositive()) {
            throw new IllegalArgumentException("geomaster.rag.worker: batch, max-attempts and durations must be positive");
        }
    }

    /** 1 min, 5 min, 25 min… before the next try. */
    Duration backoff(int attempt) {
        return Duration.ofMinutes((long) Math.pow(5, Math.max(0, Math.min(attempt, 5) - 1)));
    }
}
