package com.geomaster.core.artifacts;

import com.geomaster.core.jobs.AdaptivePoller;
import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import com.geomaster.core.rag.HybridRetriever;
import com.geomaster.core.rag.HybridRetriever.RetrievedChunk;
import com.geomaster.core.recommendations.RecommendationReadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Writes requested artifacts (artifacts REQ-9, REQ-11, REQ-14, ADR-0004): claims {@code generating}
 * rows with a lease, loads the recommendation's facts, retrieves passages, runs
 * {@link ArtifactGenerator} (which owns the grounding retry) and stores the outcome. A provider error
 * is retried with backoff up to {@link #MAX_ATTEMPTS} claims, then the artifact fails. Nothing here
 * runs inside a transaction while a model is called.
 */
public final class ArtifactWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ArtifactWorker.class);
    static final Duration POLL = Duration.ofSeconds(5);
    static final Duration LEASE = Duration.ofMinutes(5);
    static final int BATCH = 4;
    static final int MAX_ATTEMPTS = 3;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ArtifactRepository artifacts;
    private final RecommendationReadRepository recommendations;
    private final ArtifactGenerator generator;
    private final HybridRetriever retriever; // null while RAG is off: the generator then has only answer quotes
    private final WorkSignal signal;
    private final JobsProperties jobs;
    private AdaptivePoller poller;
    private volatile boolean running;

    public ArtifactWorker(ArtifactRepository artifacts, RecommendationReadRepository recommendations,
                          ArtifactGenerator generator, HybridRetriever retriever, WorkSignal signal,
                          JobsProperties jobs) {
        this.signal = signal;
        this.jobs = jobs;
        this.artifacts = artifacts;
        this.recommendations = recommendations;
        this.generator = generator;
        this.retriever = retriever;
    }

    /** Claim one batch and wait for it. The poller calls it repeatedly; tests call it directly. */
    public int drainOnce() {
        List<ArtifactRepository.Claimed> claimed = artifacts.claim(BATCH, LEASE, MAX_ATTEMPTS);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            claimed.forEach(c -> pool.submit(() -> run(c)));
        }
        return claimed.size();
    }

    void run(ArtifactRepository.Claimed c) {
        ArtifactRepository.Outcome nothing = new ArtifactRepository.Outcome(null, null, null, 0, 0, null, null);
        var rec = recommendations.get(c.accountId(), c.projectId(), c.recommendationId());
        var brand = artifacts.brand(c.accountId(), c.projectId());
        if (rec.isEmpty() || brand.isEmpty()) {
            artifacts.failed(c, "recommendation_gone", nothing);
            return;
        }
        ArtifactGenerator.Result r;
        try {
            ArtifactGenerator.Facts facts = facts(c, rec.get());
            List<RetrievedChunk> chunks = retriever == null ? List.of()
                    : retriever.retrieve(c.accountId(), c.projectId(), c.locale(), ArtifactGenerator.retrievalQuery(facts)).chunks();
            r = generator.generate(new ArtifactGenerator.Request(ArtifactType.of(c.type()).orElseThrow(), c.locale(),
                    brand.get().name(), brand.get().domain(), facts, evidence(c, rec.get()), chunks));
        } catch (RuntimeException e) { // retrieval (embedding) failure: same as a provider error
            r = new ArtifactGenerator.Result("error", e.getClass().getSimpleName(), null, List.of(), List.of(), 0,
                    null, 0, 0, null);
        }
        ArtifactRepository.Outcome spent = new ArtifactRepository.Outcome(
                r.content() == null ? null : JSON.writeValueAsString(r.content()),
                JSON.writeValueAsString(r.sources()), r.calls() == 0 ? null : r.model(), r.inputTokens(),
                r.outputTokens(), r.cost() == null ? null : r.cost().chf(),
                r.cost() == null ? null : r.cost().priceVersion());
        switch (r.status()) {
            case "ready" -> artifacts.ready(c, spent);
            case "failed" -> artifacts.failed(c, r.reason(), spent);
            default -> {
                if (c.attempt() >= MAX_ATTEMPTS) {
                    artifacts.failed(c, "provider_error", spent);
                } else {
                    artifacts.retryLater(c, r.reason(), backoff(c.attempt()));
                }
            }
        }
    }

    /** 1, 5, 25 minutes. */
    static Duration backoff(int attempt) {
        return Duration.ofMinutes((long) Math.pow(5, Math.max(0, attempt - 1)));
    }

    /** The recommendation's text in the artifact's language, else the first stored; its prompts and cited domains. */
    ArtifactGenerator.Facts facts(ArtifactRepository.Claimed c, RecommendationReadRepository.Stored s) {
        JsonNode locales = JSON.readTree(s.text()).path("locales");
        JsonNode text = locales.has(c.locale()) ? locales.get(c.locale())
                : locales.isObject() && !locales.isEmpty() ? locales.get(locales.propertyNames().iterator().next()) : null;
        String title = text == null ? s.type().replace('_', ' ') + " " + s.target() : text.path("title").asString();
        List<UUID> prompts = new ArrayList<>();
        JSON.readTree(s.affected()).path("cells").forEach(cell -> {
            UUID p = UUID.fromString(cell.path("promptId").asString());
            if (!prompts.contains(p)) {
                prompts.add(p);
            }
        });
        Map<UUID, String> texts = recommendations.promptTexts(c.accountId(), prompts);
        List<String> questions = prompts.stream().map(texts::get).filter(t -> t != null && !t.isBlank()).toList();
        return new ArtifactGenerator.Facts(s.type(), title, text == null ? "" : text.path("whyItMatters").asString(),
                text == null ? "" : text.path("startHere").asString(), questions,
                recommendations.citedDomains(c.accountId(), units(s)));
    }

    List<ArtifactGenerator.Evidence> evidence(ArtifactRepository.Claimed c, RecommendationReadRepository.Stored s) {
        Map<UUID, RecommendationReadRepository.UnitInfo> info = recommendations.units(c.accountId(), units(s));
        List<ArtifactGenerator.Evidence> out = new ArrayList<>();
        for (JsonNode e : JSON.readTree(s.evidence())) {
            var u = info.get(UUID.fromString(e.path("unitId").asString()));
            out.add(new ArtifactGenerator.Evidence(u == null ? "" : u.engine(), e.path("quote").asString()));
        }
        return out;
    }

    private static List<UUID> units(RecommendationReadRepository.Stored s) {
        List<UUID> ids = new ArrayList<>();
        JSON.readTree(s.evidence()).forEach(e -> ids.add(UUID.fromString(e.path("unitId").asString())));
        return ids;
    }

    @Override
    public void start() {
        // Adaptive polling (idle-database REQ-3, REQ-4): ArtifactService wakes it on each request.
        poller = new AdaptivePoller("artifact-poller", WorkSignal.ARTIFACT, signal, POLL, jobs.ceilingFor(POLL),
                this::drainOnce);
        poller.start();
        running = true;
        log.info("Artifact worker started");
    }

    @Override
    public void stop() {
        running = false;
        if (poller != null) {
            poller.stop();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
