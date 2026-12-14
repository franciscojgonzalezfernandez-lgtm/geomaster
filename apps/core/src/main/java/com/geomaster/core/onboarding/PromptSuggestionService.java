package com.geomaster.core.onboarding;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.accounts.ProjectService;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.PlanLimitExceededException;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.prompts.Prompt;
import com.geomaster.core.prompts.PromptRepository;
import com.geomaster.core.prompts.PromptService;
import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Suggests a full prompt set for a project (onboarding-agent REQ-1..REQ-12): sizes it to the plan's
 * free prompt slots, reads the home page once, runs one call per measurement language in parallel,
 * then validates, dedupes and records the cost of every call. Nothing is stored as a prompt here.
 */
@Service
public class PromptSuggestionService {

    private static final Logger log = LoggerFactory.getLogger(PromptSuggestionService.class);

    public record Suggestions(boolean siteRead, PromptSuggester.Profile profile, List<PromptSuggester.Suggestion> suggestions) {}

    private final ProjectService projects;
    private final AccountRepository accounts;
    private final PromptRepository prompts;
    private final Plans plans;
    private final ObjectProvider<PromptSuggester> suggester;
    private final SiteReader siteReader;
    private final SuggestionsProperties props;
    private final OnboardingCallRepository calls;
    private final PromptService promptService;
    private final ProfileRepository profiles;

    public PromptSuggestionService(ProjectService projects, AccountRepository accounts, PromptRepository prompts, Plans plans,
                                   ObjectProvider<PromptSuggester> suggester, SiteReader siteReader,
                                   SuggestionsProperties props, OnboardingCallRepository calls, PromptService promptService,
                                   ProfileRepository profiles) {
        this.projects = projects;
        this.accounts = accounts;
        this.prompts = prompts;
        this.plans = plans;
        this.suggester = suggester;
        this.siteReader = siteReader;
        this.props = props;
        this.calls = calls;
        this.promptService = promptService;
        this.profiles = profiles;
    }

    /**
     * Before a scan (REQ-21..REQ-23): when the project has no active prompt, suggest a full set and store
     * all of it. Never runs inside a transaction (the LLM calls take seconds). When suggestions are off,
     * unavailable or the plan has no free slot, nothing is stored and the caller's scan is refused as before.
     *
     * @return how many prompts were created (0 when the project already had prompts or nothing could be suggested)
     */
    public int fillIfEmpty(UUID projectId) {
        projects.get(projectId); // membership + 404 (REQ-12)
        if (!prompts.listActive(projectId).isEmpty() || suggester.getIfAvailable() == null) {
            return 0;
        }
        try {
            List<PromptService.NewPrompt> items = suggest(projectId).suggestions().stream()
                    .map(x -> new PromptService.NewPrompt(x.locale(), x.topic(), x.text())).toList();
            int created = promptService.createAll(projectId, items).created().size();
            log.info("auto-suggested {} prompts for project {} before its scan", created, projectId);
            return created;
        } catch (SuggestionsUnavailableException | PlanLimitExceededException e) {
            log.warn("no prompts auto-suggested for project {}: {}", projectId, e.getMessage());
            return 0;
        }
    }

    public Suggestions suggest(UUID projectId) {
        ProjectService.ProjectView view = projects.get(projectId); // membership + 404 (REQ-12)
        String planId = accounts.findForMember(TenantContext.accountId(), TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account")).planId();
        List<String> languages = view.languages();
        Integer limit = plans.get(planId).prompts();
        int slots = limit == null ? props.maxPerLanguage() * languages.size() : limit - prompts.countActiveForAccount();
        if (limit != null && slots <= 0) {
            throw new PlanLimitExceededException(planId, "prompts", limit); // REQ-3: no LLM call
        }
        PromptSuggester s = suggester.getIfAvailable();
        if (s == null) {
            throw new SuggestionsUnavailableException("prompt suggestions are not enabled");
        }

        Map<String, Integer> perLanguage = perLanguage(languages, slots, props.maxPerLanguage());
        if (perLanguage.isEmpty()) {
            throw new SuggestionsUnavailableException("project has no measurement language");
        }
        Map<String, Set<String>> taken = new LinkedHashMap<>();
        Map<String, List<String>> existing = new LinkedHashMap<>();
        for (Prompt p : prompts.listActive(projectId)) {
            existing.computeIfAbsent(p.locale(), k -> new ArrayList<>()).add(p.text());
            taken.computeIfAbsent(p.locale(), k -> new HashSet<>()).add(key(p.text()));
        }
        String domain = view.project().domain();
        SiteReader.Page page = siteReader.read(domain);
        PromptSuggester.Profile confirmed = profiles.find(projectId).filter(p -> p.confirmedAt() != null)
                .map(ProfileRepository.Stored::profile).orElse(null); // REQ-18: an unconfirmed guess is not used

        Map<String, Future<PromptSuggester.Result>> running = new LinkedHashMap<>();
        Map<String, Long> started = new LinkedHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var e : perLanguage.entrySet()) {
                PromptSuggester.Request request = new PromptSuggester.Request(e.getKey(), domain, view.project().country(),
                        view.project().region(), page.text(), perTopic(e.getValue()), existing.getOrDefault(e.getKey(), List.of()), confirmed);
                started.put(e.getKey(), System.nanoTime());
                running.put(e.getKey(), pool.submit(() -> s.suggest(request)));
            }
        }

        PromptSuggester.Profile profile = confirmed;
        List<PromptSuggester.Suggestion> out = new ArrayList<>();
        for (var e : running.entrySet()) {
            String locale = e.getKey();
            long latencyMs = 0;
            try {
                PromptSuggester.Result r = e.getValue().get();
                record(projectId, locale, s, r.call(), r.cost(), "ok", 0);
                List<PromptSuggester.Suggestion> kept = keep(r.suggestions(), perTopic(perLanguage.get(locale)),
                        taken.computeIfAbsent(locale, k -> new HashSet<>()));
                out.addAll(kept);
                if (profile == null && !kept.isEmpty()) {
                    profile = r.profile();
                }
            } catch (ExecutionException ex) {
                latencyMs = (System.nanoTime() - started.get(locale)) / 1_000_000;
                if (ex.getCause() instanceof SuggestionException se) {
                    record(projectId, locale, s, se.call(), se.cost(), se.outcome(), latencyMs);
                    log.warn("prompt suggestions failed for project {} locale {}: {} ({})", projectId, locale, se.outcome(), se.getMessage());
                } else {
                    record(projectId, locale, s, null, null, "error", latencyMs);
                    log.warn("prompt suggestions failed for project {} locale {}", projectId, locale, ex.getCause());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new SuggestionsUnavailableException("interrupted");
            }
        }
        if (out.isEmpty()) {
            throw new SuggestionsUnavailableException("no valid suggestion");
        }
        return new Suggestions(page.read(), profile, List.copyOf(out));
    }

    private void record(UUID projectId, String locale, PromptSuggester s, StructuredResult call, CostCalculator.Cost cost,
                        String outcome, long fallbackLatencyMs) {
        calls.record(OnboardingCallRepository.Call.of("prompt_suggestions", projectId, locale, s, call, cost, outcome, fallbackLatencyMs));
    }

    /** Free slots split evenly across languages, capped per language; zero-sized languages are left out (REQ-2). */
    static Map<String, Integer> perLanguage(List<String> languages, int slots, int maxPerLanguage) {
        Map<String, Integer> out = new LinkedHashMap<>();
        int n = languages.size();
        for (int i = 0; i < n; i++) {
            int size = Math.min(maxPerLanguage, slots / n + (i < slots % n ? 1 : 0));
            if (size > 0) {
                out.put(languages.get(i), size);
            }
        }
        return out;
    }

    /** {@code n} questions spread over the six topics as evenly as possible, in topic order (REQ-4). */
    static SequencedMap<String, Integer> perTopic(int n) {
        SequencedMap<String, Integer> out = new LinkedHashMap<>();
        List<String> topics = PromptSuggester.TOPICS;
        for (int i = 0; i < topics.size(); i++) {
            out.put(topics.get(i), n / topics.size() + (i < n % topics.size() ? 1 : 0));
        }
        return out;
    }

    /** At most the quota per topic, no duplicate of an existing prompt or of each other (REQ-4, REQ-5). */
    static List<PromptSuggester.Suggestion> keep(List<PromptSuggester.Suggestion> candidates, Map<String, Integer> quota, Set<String> taken) {
        Map<String, Integer> used = new LinkedHashMap<>();
        List<PromptSuggester.Suggestion> out = new ArrayList<>();
        for (PromptSuggester.Suggestion c : candidates) {
            int u = used.getOrDefault(c.topic(), 0);
            if (u < quota.getOrDefault(c.topic(), 0) && taken.add(key(c.text()))) {
                used.put(c.topic(), u + 1);
                out.add(c);
            }
        }
        return out;
    }

    /** Case- and whitespace-insensitive identity of a prompt text (REQ-5, REQ-14). */
    public static String key(String text) {
        return text.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }
}
