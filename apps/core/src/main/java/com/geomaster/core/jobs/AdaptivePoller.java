package com.geomaster.core.jobs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.function.IntSupplier;

/**
 * One background loop that drains a queue, then waits on its {@link WorkSignal} or an
 * {@link IdleBackoff} timeout, whichever comes first (idle-database REQ-3, REQ-4, REQ-7). Replaces
 * fixed-delay polling, which kept the database awake. A failing drain counts as work, so errors
 * retry at the base interval.
 */
public final class AdaptivePoller {

    private static final Logger log = LoggerFactory.getLogger(AdaptivePoller.class);

    private final String name;
    private final String queue;
    private final WorkSignal signal;
    private final IdleBackoff backoff;
    private final Duration firstDelay;
    private final IntSupplier drain;
    private volatile Thread thread;

    /**
     * @param drain runs one drain and returns how much work it found (0 = none)
     */
    public AdaptivePoller(String name, String queue, WorkSignal signal, Duration base, Duration ceiling,
                          IntSupplier drain) {
        this.name = name;
        this.queue = queue;
        this.signal = signal;
        this.backoff = new IdleBackoff(base, ceiling);
        this.firstDelay = base;
        this.drain = drain;
    }

    public synchronized void start() {
        if (thread == null) {
            thread = Thread.ofVirtual().name(name).start(this::loop);
        }
    }

    public synchronized void stop() {
        Thread t = thread;
        thread = null;
        if (t != null) {
            t.interrupt();
        }
    }

    public boolean isRunning() {
        return thread != null;
    }

    private void loop() {
        try {
            signal.await(queue, firstDelay);
            while (!Thread.currentThread().isInterrupted()) {
                boolean found;
                try {
                    found = drain.getAsInt() > 0;
                } catch (RuntimeException e) {
                    log.warn("{} failed: {}", name, e.toString());
                    found = true;
                }
                signal.await(queue, backoff.next(found));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
