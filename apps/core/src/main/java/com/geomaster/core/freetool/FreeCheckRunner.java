package com.geomaster.core.freetool;

import com.geomaster.core.brands.BrandNormalizer;
import com.geomaster.core.extraction.ExtractionException;
import com.geomaster.core.extraction.Extractor;
import com.geomaster.core.extraction.GroundingCheck;
import com.geomaster.core.extraction.MentionResolver;
import com.geomaster.core.observability.ScanTelemetry;
import com.geomaster.core.providers.AnswerRequest;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.Engine;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.ProviderAnswer;
import com.geomaster.core.providers.ProviderException;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.scan.CacheKey;
import com.geomaster.core.scan.LlmCallRepository;
import io.opentelemetry.api.trace.Span;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Runs one anonymous check while the visitor waits (free-tool REQ-5, REQ-8, REQ-12): home page, question,
 * engine with web search, extraction. No queue and no retries. At the time limit the check fails for the
 * visitor, but a provider call already sent is not interrupted: it is billed anyway, so its cost is still
 * recorded. No further paid step starts after that.
 */
public final class FreeCheckRunner implements AutoCloseable {

    static final String ENGINE_FAILED = "engine_failed";
    static final String EXTRACTION_FAILED = "extraction_failed";
    static final String TIMEOUT = "timeout";
    static final String INTERNAL = "internal";

    private static final Logger log = LoggerFactory.getLogger(FreeCheckRunner.class);

    private record Answer(UUID callId, String text) {}

    /** A step failed; {@code getMessage()} is the reason stored with the check. */
    private static final class StepFailed extends RuntimeException {
        StepFailed(String reason, Throwable cause) {
            super(reason, cause);
        }
    }

    private final FreeCheckRepository checks;
    private final Function<String, String> site;
    private final FreeQuestionWriter questions;
    private final List<ProviderAdapter> adapters;
    private final ProvidersProperties providers;
    private final CostCalculator costs;
    private final LlmCallRepository calls;
    private final Extractor extractor;
    private final ScanTelemetry telemetry;
    private final Duration timeout;
    private final Clock clock;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    /** @param site visible home page text of a domain, empty when it cannot be read */
    public FreeCheckRunner(FreeCheckRepository checks, Function<String, String> site, FreeQuestionWriter questions,
                           List<ProviderAdapter> adapters, ProvidersProperties providers, CostCalculator costs,
                           LlmCallRepository calls, Extractor extractor, ScanTelemetry telemetry, Duration timeout, Clock clock) {
        this.checks = checks;
        this.site = site;
        this.questions = questions;
        this.adapters = List.copyOf(adapters);
        this.providers = providers;
        this.costs = costs;
        this.calls = calls;
        this.extractor = extractor;
        this.telemetry = telemetry;
        this.timeout = timeout;
        this.clock = clock;
    }

    public boolean serves(Engine engine) {
        return adapters.stream().anyMatch(a -> a.engine() == engine);
    }

    /** Runs a check just created by {@link FreeChecks} in the background; the future ends with the check. */
    public Future<?> submit(UUID id, FreeChecks.Request r) {
        Future<?> work = threads.submit(() -> run(id, r));
        return threads.submit(() -> {
            try {
                work.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                log.warn("Free check {} on {} passed its {} limit", id, r.engine().id(), timeout);
                checks.fail(id, TIMEOUT, clock.instant());
            } catch (ExecutionException e) {
                log.error("Free check {} crashed", id, e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void run(UUID id, FreeChecks.Request r) {
        try {
            if (!checks.markRunning(id)) {
                return;
            }
            FreeQuestionWriter.Question q = question(id, r);
            if (!checks.saveQuestion(id, q)) {
                return; // timed out meanwhile
            }
            Answer answer = ask(id, r, q.text());
            if (!checks.saveAnswer(id, answer.callId())) {
                return;
            }
            checks.finish(id, new FreeCheckResult(brands(id, r.domain(), q.brand(), answer.text())), clock.instant());
        } catch (StepFailed e) {
            log.warn("Free check {} on {} failed ({}): {}", id, r.engine().id(), e.getMessage(), String.valueOf(e.getCause()));
            checks.fail(id, e.getMessage(), clock.instant());
        } catch (RuntimeException e) {
            log.error("Free check {} on {} failed unexpectedly", id, r.engine().id(), e);
            checks.fail(id, INTERNAL, clock.instant());
        }
    }

    private FreeQuestionWriter.Question question(UUID id, FreeChecks.Request r) {
        try {
            FreeQuestionWriter.Question q = questions.write(r.domain(), r.locale(), r.country(), site.apply(r.domain()));
            checks.addCost(id, q.costChf());
            return q;
        } catch (FreeQuestionException e) {
            checks.addCost(id, e.costChf());
            throw new StepFailed(e.reason(), e);
        }
    }

    /** The day's cached answer when a scan or another check asked the same, else a new call (FR-SCN-04). */
    private Answer ask(UUID id, FreeChecks.Request r, String question) {
        ProvidersProperties.EngineProperties engine = providers.engine(r.engine());
        String key = CacheKey.of(question, r.engine(), engine.model(), r.locale(), r.country(), null,
                LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC));
        Optional<UUID> cached = calls.findByCacheKey(key);
        if (cached.isPresent()) {
            return new Answer(cached.get(), checks.answerText(cached.get()));
        }
        ProviderAdapter adapter = adapters.stream().filter(a -> a.engine() == r.engine()).findFirst()
                .orElseThrow(() -> new StepFailed(ENGINE_FAILED, new IllegalStateException("engine not enabled")));
        Span span = telemetry.startCall(r.engine().id(), engine.model(), question);
        ProviderAnswer a;
        try {
            a = adapter.answerWithSearch(new AnswerRequest(question, r.locale(), r.country(), null, engine.maxSearches()));
        } catch (RuntimeException e) {
            telemetry.callFailed(span, e);
            if (e instanceof ProviderException p && p.outOfCredit()) {
                log.error("Provider {} is out of credit: top the account up", r.engine().id());
            }
            throw new StepFailed(ENGINE_FAILED, e);
        }
        CostCalculator.Cost cost = costs.cost(r.engine(), a);
        telemetry.callSucceeded(span, a.model(), a.usage().inputTokens(), a.usage().outputTokens(), a.searchCount(),
                cost.chf(), cost.priceVersion(), a.text());
        UUID callId = calls.insert(key, r.engine(), r.locale(), r.country(), null, question, a, cost.chf(), cost.priceVersion());
        return new Answer(callId, a.text());
    }

    private List<FreeCheckResult.Brand> brands(UUID id, String domain, String brand, String answer) {
        Span span = telemetry.startExtraction(id, id, extractor.model(), extractor.version().version(), 1, answer);
        Extractor.Extraction x;
        try {
            x = extractor.extract(answer);
        } catch (ExtractionException e) {
            if (e.cost() != null) {
                checks.addCost(id, e.cost().chf());
            }
            telemetry.extractionFailed(span, e.reason(), e);
            throw new StepFailed(EXTRACTION_FAILED, e);
        }
        checks.addCost(id, x.cost().chf());
        telemetry.extractionUsage(span, x.call().model(), x.call().inputTokens(), x.call().outputTokens(), x.cost().chf(),
                x.cost().priceVersion());
        GroundingCheck.Result grounded = GroundingCheck.apply(answer, x.brands());
        telemetry.extractionDone(span, grounded.kept().size(), grounded.rejections() + x.dropped(), x.call().json());
        return resolve(domain, brand, grounded);
    }

    /** Same matching as a project's scan: one entry per brand, the visitor's found by name or domain. */
    static List<FreeCheckResult.Brand> resolve(String domain, String brand, GroundingCheck.Result grounded) {
        String domainKey = BrandNormalizer.domain(domain);
        Set<String> keys = Stream.of(BrandNormalizer.name(brand), domainKey).filter(k -> !k.isEmpty()).collect(Collectors.toSet());
        MentionResolver.BrandKeys own = new MentionResolver.BrandKeys(new UUID(0, 0), MentionResolver.OWN, keys,
                domainKey.isEmpty() ? Set.of() : Set.of(domainKey), Set.of(domain));
        List<MentionResolver.Extracted> rows = new ArrayList<>();
        for (GroundingCheck.Grounded g : grounded.kept()) {
            String key = BrandNormalizer.name(g.brand().name());
            if (!key.isEmpty()) {
                rows.add(new MentionResolver.Extracted(g.brand().ordinal(), g.brand().name(), key, g.brand().domain(),
                        g.brand().sentiment(), g.brand().recommended(), g.position()));
            }
        }
        return new MentionResolver(List.of(own)).mentions(rows).stream()
                .map(m -> new FreeCheckResult.Brand(m.extractedName(), m.position(), m.brandId() != null)).toList();
    }

    /** Does not wait: a check cut off by a restart reads as failed after the time limit. */
    @Override
    public void close() {
        threads.shutdown();
    }
}
