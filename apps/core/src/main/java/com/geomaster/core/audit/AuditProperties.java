package com.geomaster.core.audit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Web audit worker settings (web-audit design).
 *
 * <pre>
 * geomaster.audit.enabled=true
 * geomaster.audit.max-age=6d          # a project is audited again when its last audit is older
 * geomaster.audit.poll-interval=30s
 * geomaster.audit.sweep-interval=5m
 * geomaster.audit.batch=5
 * geomaster.audit.lease=2m
 * geomaster.audit.max-attempts=3
 * geomaster.audit.fetch-timeout=10s
 * </pre>
 */
@ConfigurationProperties("geomaster.audit")
public record AuditProperties(Boolean enabled, Duration maxAge, Duration pollInterval, Duration sweepInterval,
                              Integer batch, Duration lease, Integer maxAttempts, Duration fetchTimeout) {

    public AuditProperties {
        enabled = enabled == null || enabled;
        maxAge = maxAge == null ? Duration.ofDays(6) : maxAge;
        pollInterval = pollInterval == null ? Duration.ofSeconds(30) : pollInterval;
        sweepInterval = sweepInterval == null ? Duration.ofMinutes(5) : sweepInterval;
        batch = batch == null ? 5 : batch;
        lease = lease == null ? Duration.ofMinutes(2) : lease;
        maxAttempts = maxAttempts == null ? 3 : maxAttempts;
        fetchTimeout = fetchTimeout == null ? Duration.ofSeconds(10) : fetchTimeout;
        if (batch < 1 || maxAttempts < 1) {
            throw new IllegalArgumentException("geomaster.audit batch and max-attempts must be >= 1");
        }
    }

    /** Backoff before the next try after {@code attempt} failed: 1, 4, 16 minutes… */
    public Duration backoff(int attempt) {
        return Duration.ofMinutes((long) Math.pow(4, Math.max(0, attempt - 1)));
    }

    public static AuditProperties defaults() {
        return new AuditProperties(null, null, null, null, null, null, null, null);
    }
}
