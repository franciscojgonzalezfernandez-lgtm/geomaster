package com.geomaster.core.recommendations;

import com.geomaster.core.budget.BudgetGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lazy per-locale translation of model-written recommendation text (recommendations REQ-9, REQ-10).
 * A read in a language the row has no text for asks for one translation and is served the stored
 * language meanwhile; the result is cached in the row, so each recommendation and language is
 * translated once. Requests in flight are deduplicated per instance; the row update refuses to
 * overwrite, so two instances at worst pay twice. Never throws into the read path.
 */
public class TranslationService {

    private static final Logger log = LoggerFactory.getLogger(TranslationService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RecommendationRepository repo;
    private final RecommendationTranslator translator;
    private final BudgetGuard budget;
    private final ExecutorService runners;
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    /** @param translator null when translation is disabled; requests are then ignored */
    public TranslationService(RecommendationRepository repo, RecommendationTranslator translator, BudgetGuard budget) {
        this.repo = repo;
        this.translator = translator;
        this.budget = budget;
        this.runners = translator != null && translator.props().async() ? Executors.newVirtualThreadPerTaskExecutor() : null;
    }

    public boolean enabled() {
        return translator != null;
    }

    /** Asks for {@code locale} text of one recommendation; returns at once unless translation is synchronous. */
    public void request(UUID accountId, UUID projectId, UUID id, String locale) {
        if (translator == null || !inFlight.add(id + ":" + locale)) {
            return;
        }
        Runnable task = () -> {
            try {
                translate(accountId, projectId, id, locale);
            } catch (RuntimeException e) {
                log.warn("recommendation translation failed id={} locale={}: {}", id, locale, e.getClass().getSimpleName());
            } finally {
                inFlight.remove(id + ":" + locale);
            }
        };
        if (runners == null) {
            task.run();
        } else {
            runners.execute(task);
        }
    }

    void translate(UUID accountId, UUID projectId, UUID id, String locale) {
        if (!budget.allowRecommendationWriting(accountId).allowed()) {
            return;
        }
        JsonNode text = repo.text(accountId, id).map(JSON::readTree).orElse(null);
        if (text == null || !"model".equals(text.path("source").asString()) || !text.path("locales").isObject()
                || text.path("locales").isEmpty() || text.path("locales").has(locale)) {
            return;
        }
        String from = text.path("locales").propertyNames().iterator().next();
        RecommendationTranslator.Result r = translator.translate(text.path("locales").get(from), from, locale);
        if (r.call() != null) {
            repo.recordTranslation(accountId, projectId, new RecommendationRepository.Call("translate", locale,
                    translator.props().model(), r.call().model(), r.call().inputTokens(), r.call().outputTokens(),
                    r.cost() == null ? BigDecimal.ZERO : r.cost().chf(), translator.props().prices().version(),
                    r.call().latency().toMillis(), r.outcome()));
        }
        if (r.body() != null) {
            repo.addTranslation(accountId, id, locale, JSON.writeValueAsString(r.body()));
        }
    }
}
