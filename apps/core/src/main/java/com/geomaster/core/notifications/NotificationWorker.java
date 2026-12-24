package com.geomaster.core.notifications;

import com.geomaster.core.jobs.AdaptivePoller;
import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.time.Clock;
import java.util.List;

/**
 * Fills the outbox with what members must be told and has web send it (notifications REQ-1, REQ-4, REQ-5,
 * REQ-9..REQ-11). It only reads scans, so nothing here can hold one up. Woken after each analysis
 * sweep; the time-based rules are picked up at the idle ceiling at the latest.
 */
public final class NotificationWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(NotificationWorker.class);

    private final NotificationRepository outbox;
    private final NotificationSender sender;
    private final NotificationProperties props;
    private final WorkSignal signal;
    private final JobsProperties jobs;
    private final Clock clock;
    private volatile AdaptivePoller poller;

    public NotificationWorker(NotificationRepository outbox, NotificationSender sender, NotificationProperties props,
                              WorkSignal signal, JobsProperties jobs, Clock clock) {
        this.outbox = outbox;
        this.sender = sender;
        this.props = props;
        this.signal = signal;
        this.jobs = jobs;
        this.clock = clock;
    }

    /** One round: enqueue, expire, deliver one batch. Returns how much it did; tests call it directly. */
    public int runOnce() {
        int n = outbox.enqueueFinished() + outbox.enqueueFailed() + outbox.enqueueWeekly(clock.instant())
                + outbox.expire(props.maxAttempts());
        outbox.ensurePreferences();
        List<NotificationRepository.Claimed> batch = outbox.claim(props.batch(), props.lease());
        batch.forEach(this::deliver);
        return n + batch.size();
    }

    private void deliver(NotificationRepository.Claimed c) {
        NotificationSender.Outcome o;
        try {
            o = sender.send(c.id());
        } catch (RuntimeException e) {
            o = NotificationSender.Outcome.retry(e.getClass().getSimpleName());
        }
        switch (o.result()) {
            case SENT -> outbox.finish(c, "sent", null);
            case GONE -> outbox.finish(c, "skipped", null);
            case RETRY -> {
                if (c.attempt() < props.maxAttempts()) {
                    outbox.retryLater(c, o.error(), props.backoff(c.attempt()));
                } else {
                    outbox.finish(c, "failed", o.error());
                }
                log.warn("Notification {} not delivered (attempt {}): {}", c.id(), c.attempt(), o.error());
            }
        }
    }

    @Override
    public boolean isAutoStartup() {
        return props.enabled();
    }

    @Override
    public void start() {
        poller = new AdaptivePoller("notification-poller", WorkSignal.NOTIFICATION, signal, props.pollInterval(),
                jobs.ceilingFor(props.pollInterval()), this::runOnce);
        poller.start();
        log.info("Notification worker started");
    }

    @Override
    public void stop() {
        AdaptivePoller p = poller;
        poller = null;
        if (p != null) {
            p.stop();
        }
    }

    @Override
    public boolean isRunning() {
        return poller != null;
    }
}
