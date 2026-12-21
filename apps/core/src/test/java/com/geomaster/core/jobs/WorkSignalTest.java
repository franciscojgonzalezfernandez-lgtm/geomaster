package com.geomaster.core.jobs;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class WorkSignalTest {

    final WorkSignal signal = new WorkSignal();

    @AfterEach
    void clear() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void wakeOutsideATransactionFiresAtOnceAndWakesCollapse() throws Exception {
        signal.wake(WorkSignal.SCAN);
        signal.wake(WorkSignal.SCAN);
        assertThat(signal.await(WorkSignal.SCAN, Duration.ofSeconds(5))).isTrue();
        assertThat(signal.await(WorkSignal.SCAN, Duration.ofMillis(50))).as("second wake collapsed").isFalse();
        assertThat(signal.await(WorkSignal.AUDIT, Duration.ofMillis(50))).as("other queue").isFalse();
    }

    @Test
    void wakeInsideATransactionFiresOnlyAfterCommit() throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        signal.wake(WorkSignal.ARTIFACT);
        assertThat(signal.await(WorkSignal.ARTIFACT, Duration.ofMillis(50))).as("before commit").isFalse();
        TransactionSynchronizationUtils.triggerAfterCommit();
        assertThat(signal.await(WorkSignal.ARTIFACT, Duration.ofSeconds(5))).isTrue();
    }

    @Test
    void rolledBackTransactionWakesNoOne() throws Exception {
        TransactionSynchronizationManager.initSynchronization();
        signal.wake(WorkSignal.INDEX);
        TransactionSynchronizationManager.clearSynchronization(); // rollback: afterCommit never runs
        assertThat(signal.await(WorkSignal.INDEX, Duration.ofMillis(50))).isFalse();
    }

    @Test
    void pollerDrainsAtOnceWhenWokenAndStops() throws Exception {
        AtomicInteger drains = new AtomicInteger();
        AdaptivePoller poller = new AdaptivePoller("test poller", WorkSignal.EXTRACTION, signal,
                Duration.ofMinutes(10), Duration.ofMinutes(10), drains::incrementAndGet);
        poller.start();
        signal.wake(WorkSignal.EXTRACTION);
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (drains.get() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(drains.get()).as("drained before its 10-minute timeout").isEqualTo(1);
        assertThat(poller.isRunning()).isTrue();
        poller.stop();
        assertThat(poller.isRunning()).isFalse();
    }

    @Test
    void failingDrainKeepsTheLoopAlive() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AdaptivePoller poller = new AdaptivePoller("failing poller", WorkSignal.AUDIT, signal,
                Duration.ofMillis(10), Duration.ofMillis(10), () -> {
                    calls.incrementAndGet();
                    throw new IllegalStateException("boom");
                });
        poller.start();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (calls.get() < 3 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        poller.stop();
        assertThat(calls.get()).isGreaterThanOrEqualTo(3);
    }
}
