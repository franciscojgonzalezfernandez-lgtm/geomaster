package com.geomaster.core.rag;

import com.geomaster.core.jobs.AdaptivePoller;
import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import java.util.ArrayList;
import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.ProviderException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Reads the queued pages into the RAG index (artifacts REQ-2..REQ-6, ADR-0004): fetch, split, compare
 * with the last content, embed only what changed, and replace the page's chunks in one transaction.
 * Network and model calls run outside any transaction. Projects run in parallel; the pages of one
 * project run one after the other, so a client's site never gets more than one request at a time.
 */
public final class IndexWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(IndexWorker.class);
    private static final Duration BUDGET_DELAY = Duration.ofHours(1);
    private static final int SITES_PER_SWEEP = 5;

    private final IndexJob job;
    private final IndexRepository pages;
    private final Supplier<SiteCrawler> crawlers;
    private final Chunker chunker;
    private final Embeddings embeddings;
    private final String embeddingModel;
    private final BudgetGuard budget;
    private final Plans plans;
    private final IndexWorkerProperties props;
    private final WorkSignal signal;
    private final JobsProperties jobs;
    private final List<AdaptivePoller> pollers = new ArrayList<>();
    private volatile boolean running;

    public IndexWorker(IndexJob job, IndexRepository pages, Supplier<SiteCrawler> crawlers, Chunker chunker,
                       Embeddings embeddings, String embeddingModel, BudgetGuard budget, Plans plans,
                       IndexWorkerProperties props, WorkSignal signal, JobsProperties jobs) {
        this.signal = signal;
        this.jobs = jobs;
        this.job = job;
        this.pages = pages;
        this.crawlers = crawlers;
        this.chunker = chunker;
        this.embeddings = embeddings;
        this.embeddingModel = embeddingModel;
        this.budget = budget;
        this.plans = plans;
        this.props = props;
    }

    /** Claim one batch and wait for it. The poller calls it repeatedly; tests call it directly. */
    public int drainOnce() {
        List<IndexRepository.Page> claimed = pages.claim(plans.idsAllowingArtifacts(), props.batch(), props.lease(), props.maxAttempts());
        Map<UUID, List<IndexRepository.Page>> byProject = claimed.stream()
                .collect(Collectors.groupingBy(IndexRepository.Page::projectId, LinkedHashMap::new, Collectors.toList()));
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            byProject.values().forEach(batch -> pool.submit(() -> runProject(batch)));
        }
        return claimed.size();
    }

    private void runProject(List<IndexRepository.Page> batch) {
        SiteCrawler crawler = crawlers.get(); // caches robots.txt for this batch
        for (IndexRepository.Page p : batch) {
            try {
                if (budget.allowIndexing(p.accountId()).allowed()) {
                    index(p, crawler);
                } else {
                    pages.defer(p, "budget_paused", BUDGET_DELAY);
                }
            } catch (RuntimeException e) {
                log.warn("Indexing page {} crashed: {}", p.id(), e.toString());
                retryOrFail(p, "unexpected");
            }
        }
    }

    private void index(IndexRepository.Page p, SiteCrawler crawler) {
        URI url = URI.create(p.url());
        SiteCrawler.Fetched f = "own".equals(p.kind()) ? crawler.fetch(url, p.domain()) : crawler.fetchCited(url);
        if (!f.ok()) {
            fetchFailed(p, f.reason());
            return;
        }
        Chunker.ChunkedPage page = chunker.chunk(f.html());
        if (page.locale() == null) {
            pages.skip(p, "unsupported_language");
            return;
        }
        if (page.chunks().isEmpty()) {
            pages.skip(p, "empty");
            return;
        }
        String finalUrl = f.url().toString();
        if (pages.isDuplicate(p, page.contentHash(), finalUrl)) {
            pages.skip(p, "duplicate");
            return;
        }
        if (page.contentHash().equals(p.contentHash()) && pages.hasChunks(p, embeddingModel)) {
            pages.markUnchanged(p);
            return;
        }
        List<String> texts = page.chunks().stream()
                .map(c -> c.heading() == null || c.heading().isBlank() ? c.text() : c.heading() + "\n" + c.text()).toList();
        EmbeddingProvider.EmbeddingResult r;
        try {
            r = embeddings.embed(p.accountId(), p.projectId(), p.id(), texts, EmbeddingProvider.Purpose.INDEX);
        } catch (ProviderException e) {
            log.warn("Embedding page {} failed: {}", p.id(), e.getMessage());
            if (e.retryable()) {
                retryOrFail(p, "embedding_failed");
            } else {
                pages.fail(p, "embedding_failed");
            }
            return;
        }
        if (!pages.store(p, page, finalUrl, r.vectors(), embeddingModel)) {
            log.info("Page {} lost its lease; another worker has it", p.id());
        }
    }

    private void fetchFailed(IndexRepository.Page p, String reason) {
        if (reason.equals("io_error") || reason.equals("robots_unavailable") || reason.startsWith("http_5")
                || reason.equals("http_429") || reason.equals("http_408")) {
            retryOrFail(p, reason);
        } else if (reason.equals("robots_disallowed")) {
            pages.skip(p, reason);
        } else if (reason.startsWith("http_4")) {
            pages.failAndDrop(p, reason);
        } else {
            pages.fail(p, reason);
        }
    }

    private void retryOrFail(IndexRepository.Page p, String reason) {
        if (p.attempt() < props.maxAttempts()) {
            pages.retryLater(p, reason, props.backoff(p.attempt()));
        } else {
            pages.fail(p, reason);
        }
    }

    @Override
    public void start() {
        // Adaptive polling (idle-database REQ-3..REQ-5): the sweeps queue pages and wake the drain; a new
        // project wakes the sweeps; both back off to the idle ceiling.
        pollers.add(new AdaptivePoller("index-poller", WorkSignal.INDEX, signal, props.pollInterval(),
                jobs.ceilingFor(props.pollInterval()), this::drainOnce));
        pollers.add(new AdaptivePoller("index-sweep", WorkSignal.INDEX_SWEEP, signal, props.sweepInterval(),
                jobs.ceilingFor(props.sweepInterval()), this::sweepOnce));
        pollers.forEach(AdaptivePoller::start);
        running = true;
        log.info("Index worker started ({})", embeddingModel);
    }

    /** Queue cited pages and own sites due for indexing; wakes the drain when it queued any. */
    int sweepOnce() {
        int n = 0;
        try {
            n += job.enqueueCited();
        } catch (RuntimeException e) {
            log.warn("Cited page sweep failed: {}", e.toString());
        }
        try {
            n += job.enqueueOwn(SITES_PER_SWEEP);
        } catch (RuntimeException e) {
            log.warn("Own site sweep failed: {}", e.toString());
        }
        if (n > 0) {
            signal.wake(WorkSignal.INDEX);
        }
        return n;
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
