package com.geomaster.core.jobs;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * In-process wake-ups for queue pollers (idle-database REQ-4). Code that enqueues work calls
 * {@link #wake}; inside a transaction the wake fires after commit, so the woken poller sees the row,
 * and a rolled-back transaction wakes no one. A lost wake only delays work until the poller's own
 * timeout (REQ-7). Several wakes before the poller looks collapse into one.
 */
public final class WorkSignal {

    /** Queue names used across core. */
    public static final String SCAN = "scan";
    public static final String EXTRACTION = "extraction";
    public static final String ARTIFACT = "artifact";
    public static final String AUDIT = "audit";
    public static final String INDEX = "index";
    public static final String NOTIFICATION = "notification";
    /** Sweeps that look for new work (stale audits, pages to index); woken when a project is created. */
    public static final String AUDIT_SWEEP = "audit-sweep";
    public static final String INDEX_SWEEP = "index-sweep";

    /** Each engine has its own scan poller, so its own queue name. */
    public static String scan(String engineId) {
        return SCAN + ":" + engineId;
    }

    private final ConcurrentMap<String, Semaphore> queues = new ConcurrentHashMap<>();

    public void wake(String queue) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    fire(queue);
                }
            });
        } else {
            fire(queue);
        }
    }

    /**
     * Wait until {@code queue} is woken or {@code timeout} passes.
     *
     * @return true if woken
     */
    public boolean await(String queue, Duration timeout) throws InterruptedException {
        Semaphore s = semaphore(queue);
        boolean woken = s.tryAcquire(timeout.toMillis(), TimeUnit.MILLISECONDS);
        s.drainPermits();
        return woken;
    }

    private void fire(String queue) {
        Semaphore s = semaphore(queue);
        if (s.availablePermits() == 0) {
            s.release();
        }
    }

    private Semaphore semaphore(String queue) {
        return queues.computeIfAbsent(queue, q -> new Semaphore(0));
    }
}
