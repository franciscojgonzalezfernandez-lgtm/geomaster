package com.geomaster.core.jobs;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Queue poller settings shared by every worker (idle-database design).
 *
 * <pre>
 * geomaster.jobs.idle-ceiling=15m   # longest wait between drains of an idle queue
 * </pre>
 */
@ConfigurationProperties("geomaster.jobs")
public record JobsProperties(Duration idleCeiling) {

    public JobsProperties {
        idleCeiling = idleCeiling == null ? Duration.ofMinutes(15) : idleCeiling;
        if (!idleCeiling.isPositive()) {
            throw new IllegalArgumentException("geomaster.jobs.idle-ceiling must be positive");
        }
    }

    /** The ceiling for a queue whose base interval is {@code base}: never below the base. */
    public Duration ceilingFor(Duration base) {
        return idleCeiling.compareTo(base) < 0 ? base : idleCeiling;
    }
}
