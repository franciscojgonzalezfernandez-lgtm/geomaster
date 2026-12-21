package com.geomaster.core.jobs;

import java.time.Duration;

/**
 * Wait between drains of a queue (idle-database REQ-3): the base interval while there is work, then
 * doubling after each empty drain up to the idle ceiling, back to the base as soon as work shows up.
 * Not thread-safe: one instance per poller loop.
 */
public final class IdleBackoff {

    private final Duration base;
    private final Duration ceiling;
    private Duration current;

    public IdleBackoff(Duration base, Duration ceiling) {
        if (base == null || !base.isPositive() || ceiling == null || ceiling.compareTo(base) < 0) {
            throw new IllegalArgumentException("need 0 < base <= ceiling, got " + base + " and " + ceiling);
        }
        this.base = base;
        this.ceiling = ceiling;
        this.current = base;
    }

    /** The wait before the next drain, given whether the last drain found work. */
    public Duration next(boolean foundWork) {
        if (foundWork) {
            current = base;
            return base;
        }
        Duration wait = current;
        Duration doubled = current.multipliedBy(2);
        current = doubled.compareTo(ceiling) > 0 ? ceiling : doubled;
        return wait;
    }
}
