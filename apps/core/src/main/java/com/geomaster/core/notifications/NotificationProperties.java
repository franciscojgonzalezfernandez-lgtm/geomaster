package com.geomaster.core.notifications;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

/**
 * Notification worker settings (notifications design). Off by default (REQ-13).
 *
 * <pre>
 * geomaster.notifications.enabled=false
 * geomaster.notifications.web-url=http://localhost:3000
 * geomaster.notifications.poll-interval=1m
 * geomaster.notifications.batch=20
 * geomaster.notifications.lease=5m
 * geomaster.notifications.max-attempts=5
 * geomaster.notifications.timeout=30s
 * </pre>
 */
@ConfigurationProperties("geomaster.notifications")
public record NotificationProperties(Boolean enabled, URI webUrl, Duration pollInterval, Integer batch, Duration lease,
                                     Integer maxAttempts, Duration timeout) {

    public NotificationProperties {
        enabled = enabled != null && enabled;
        webUrl = webUrl == null ? URI.create("http://localhost:3000") : webUrl;
        pollInterval = pollInterval == null ? Duration.ofMinutes(1) : pollInterval;
        batch = batch == null ? 20 : batch;
        lease = lease == null ? Duration.ofMinutes(5) : lease;
        maxAttempts = maxAttempts == null ? 5 : maxAttempts;
        timeout = timeout == null ? Duration.ofSeconds(30) : timeout;
        if (batch < 1 || maxAttempts < 1) {
            throw new IllegalArgumentException("geomaster.notifications batch and max-attempts must be >= 1");
        }
    }

    /** Wait before the next try after {@code attempt} failed: 1, 5, 25, 125 minutes. */
    public Duration backoff(int attempt) {
        return Duration.ofMinutes((long) Math.pow(5, Math.max(0, attempt - 1)));
    }

    public static NotificationProperties defaults() {
        return new NotificationProperties(null, null, null, null, null, null, null);
    }
}
