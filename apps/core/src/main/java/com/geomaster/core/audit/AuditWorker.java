package com.geomaster.core.audit;

import com.geomaster.core.jobs.AdaptivePoller;
import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import java.util.ArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Queues stale audits and runs queued ones (web-audit REQ-4, REQ-5, REQ-7). Audits make no LLM call,
 * so no plan gate or budget check applies; each project's site gets at most four requests per audit.
 */
public final class AuditWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AuditWorker.class);
    private static final int SWEEP_LIMIT = 50;

    private final AuditRepository audits;
    private final WebAuditor auditor;
    private final AuditProperties props;
    private final WorkSignal signal;
    private final JobsProperties jobs;
    private final List<AdaptivePoller> pollers = new ArrayList<>();
    private volatile boolean running;

    public AuditWorker(AuditRepository audits, WebAuditor auditor, AuditProperties props, WorkSignal signal,
                       JobsProperties jobs) {
        this.signal = signal;
        this.jobs = jobs;
        this.audits = audits;
        this.auditor = auditor;
        this.props = props;
    }

    /** Queue audits for projects not audited within {@code max-age}. */
    public int sweepOnce() {
        return audits.enqueueStale(props.maxAge(), SWEEP_LIMIT);
    }

    /** Claim one batch and run it. The poller calls it repeatedly; tests call it directly. */
    public int drainOnce() {
        List<AuditRepository.Job> jobs = audits.claim(props.batch(), props.lease(), props.maxAttempts());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            jobs.forEach(job -> pool.submit(() -> run(job)));
        }
        return jobs.size();
    }

    void run(AuditRepository.Job job) {
        try {
            WebAuditor.Outcome o = auditor.audit(job.domain(), job.locales());
            if (o.result() != null) {
                if (!audits.complete(job, o.result())) {
                    log.info("Audit {} lost its lease; another worker has it", job.id());
                }
            } else if (o.retryable() && job.attempt() < props.maxAttempts()) {
                audits.retryLater(job, o.failure(), props.backoff(job.attempt()));
            } else {
                audits.fail(job, o.failure());
            }
        } catch (RuntimeException e) {
            log.warn("Audit {} crashed: {}", job.id(), e.toString());
            if (job.attempt() < props.maxAttempts()) {
                audits.retryLater(job, "unexpected", props.backoff(job.attempt()));
            } else {
                audits.fail(job, "unexpected");
            }
        }
    }

    @Override
    public boolean isAutoStartup() {
        return props.enabled();
    }

    @Override
    public void start() {
        // Adaptive polling (idle-database REQ-3..REQ-5): a manual audit wakes the drain, a new project
        // wakes the sweep, and both back off to the idle ceiling.
        pollers.add(new AdaptivePoller("audit-poller", WorkSignal.AUDIT, signal, props.pollInterval(),
                jobs.ceilingFor(props.pollInterval()), this::drainOnce));
        pollers.add(new AdaptivePoller("audit-sweep", WorkSignal.AUDIT_SWEEP, signal, props.sweepInterval(),
                jobs.ceilingFor(props.sweepInterval()), () -> {
                    int n = sweepOnce();
                    if (n > 0) {
                        signal.wake(WorkSignal.AUDIT);
                    }
                    return n;
                }));
        pollers.forEach(AdaptivePoller::start);
        running = true;
        log.info("Web audit worker started");
    }

    @Override
    public void stop() {
        running = false;
        pollers.forEach(AdaptivePoller::stop);
        pollers.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
