package com.geomaster.core.score;

import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Prompts view (dashboard REQ-4, REQ-7, REQ-8) over the same window and filters as
 * {@link ScoreSummaryService}: topic presence uses the same answers with data and the Wilson
 * interval, so its numbers agree with the summary's presence axis for that topic.
 */
@Service
public class PromptsViewService {

    static final List<String> TOPIC_ORDER = List.of("reviews", "pricing", "use_cases", "alternatives", "how_to", "comparison");
    static final List<String> ENGINE_ORDER = List.of("openai", "gemini", "claude");

    private final AccountRepository accounts;
    private final ScoreReadRepository reads;
    private final WindowLoader windows;
    private final AnswerFactRepository facts;
    private final PromptsViewRepository prompts;

    public PromptsViewService(AccountRepository accounts, ScoreReadRepository reads, WindowLoader windows,
                              AnswerFactRepository facts, PromptsViewRepository prompts) {
        this.accounts = accounts;
        this.reads = reads;
        this.windows = windows;
        this.facts = facts;
        this.prompts = prompts;
    }

    public PromptsView view(UUID projectId, String engine, String locale, String topic) {
        UUID account = TenantContext.accountId();
        accounts.findForMember(account, TenantContext.userId()).orElseThrow(() -> new NotFoundException("account"));
        var filters = new ScoreSummaryView.Filters(
                ScoreSummaryService.check("engine", engine, ScoreSummaryService.ENGINES),
                ScoreSummaryService.check("locale", locale, ScoreSummaryService.LOCALES),
                ScoreSummaryService.check("topic", topic, ScoreSummaryService.TOPICS));
        if (!reads.projectInAccount(account, projectId)) {
            throw new NotFoundException("project");
        }
        var window = windows.latestAnalysedScan(account, projectId).flatMap(end -> windows.endingAt(account, end));
        if (window.isEmpty()) {
            String state = reads.scanActive(account, projectId) ? "scanning" : "no_data";
            return new PromptsView(state, null, filters, Estimate.MIN_N, List.of(), List.of());
        }
        ScoreWindow w = window.get();
        List<AnswerFact> matching = facts.facts(w).stream()
                .filter(f -> ScoreSummaryService.matches(filters, f.engine(), f.locale(), f.topic())).toList();
        // One prompt's figures also use its key runs; a topic's would weigh the key prompts double (REQ-26, REQ-27).
        UUID[] scans = windows.withKeyRuns(w);
        List<AnswerFact> perPrompt = facts.facts(account, scans).stream()
                .filter(f -> ScoreSummaryService.matches(filters, f.engine(), f.locale(), f.topic())).toList();
        Map<UUID, String> sentiments = prompts.ownSentiments(w);
        Map<UUID, PromptsViewRepository.FirstBrand> firsts = prompts.firstBrands(account, scans);

        List<PromptsView.TopicView> topics = TOPIC_ORDER.stream()
                .map(t -> topic(t, matching.stream().filter(f -> t.equals(f.topic())).toList(), sentiments))
                .filter(t -> t.answers() > 0)
                .toList();

        Map<UUID, List<AnswerFact>> byPrompt = new LinkedHashMap<>();
        perPrompt.forEach(f -> byPrompt.computeIfAbsent(f.promptId(), k -> new ArrayList<>()).add(f));
        Map<UUID, String> texts = prompts.promptTexts(account, byPrompt.keySet());
        List<PromptsView.PromptRow> rows = byPrompt.entrySet().stream()
                .map(e -> promptRow(e.getKey(), texts.get(e.getKey()), e.getValue(), firsts))
                .sorted(Comparator.comparingInt((PromptsView.PromptRow r) -> TOPIC_ORDER.indexOf(r.topic()))
                        .thenComparing(r -> r.text() == null ? "" : r.text().toLowerCase(Locale.ROOT))
                        .thenComparing(PromptsView.PromptRow::promptId))
                .toList();
        return new PromptsView("ready", w.endScanId(), filters, Estimate.MIN_N, topics, rows);
    }

    private static PromptsView.TopicView topic(String topic, List<AnswerFact> answers, Map<UUID, String> sentiments) {
        int hits = 0;
        int positive = 0;
        int neutral = 0;
        int negative = 0;
        for (AnswerFact f : answers) {
            if (!f.ownMentioned()) {
                continue;
            }
            hits++;
            switch (sentiments.getOrDefault(f.unitId(), "neutral")) {
                case "positive" -> positive++;
                case "negative" -> negative++;
                default -> neutral++;
            }
        }
        return new PromptsView.TopicView(topic, answers.size(),
                ScoreSummaryService.estimate(Wilson.estimate(hits, answers.size())),
                new PromptsView.Sentiment(positive, neutral, negative));
    }

    private static PromptsView.PromptRow promptRow(UUID promptId, String text, List<AnswerFact> answers,
                                                   Map<UUID, PromptsViewRepository.FirstBrand> firsts) {
        AnswerFact any = answers.getFirst();
        List<PromptsView.EngineRow> engines = ENGINE_ORDER.stream()
                .map(e -> answers.stream().filter(f -> e.equals(f.engine())).toList())
                .filter(l -> !l.isEmpty())
                .map(l -> new PromptsView.EngineRow(l.getFirst().engine(), l.size(),
                        (int) l.stream().filter(AnswerFact::ownMentioned).count(), topBrand(l, firsts)))
                .toList();
        return new PromptsView.PromptRow(promptId, text, any.locale(), any.topic(), engines);
    }

    /**
     * The brand named first most often across {@code answers}; ties go to the brand that reached the
     * count first in window order, so the result is stable. Untracked names group case-insensitively.
     */
    static PromptsView.TopBrand topBrand(List<AnswerFact> answers, Map<UUID, PromptsViewRepository.FirstBrand> firsts) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, PromptsViewRepository.FirstBrand> brands = new LinkedHashMap<>();
        String best = null;
        for (AnswerFact f : answers) {
            PromptsViewRepository.FirstBrand b = firsts.get(f.unitId());
            if (b == null) {
                continue;
            }
            String key = b.brandId() != null ? b.brandId().toString() : "u:" + b.name().strip().toLowerCase(Locale.ROOT);
            brands.putIfAbsent(key, b);
            int n = counts.merge(key, 1, Integer::sum);
            if (best == null || n > counts.get(best)) {
                best = key;
            }
        }
        if (best == null) {
            return null;
        }
        PromptsViewRepository.FirstBrand b = brands.get(best);
        return new PromptsView.TopBrand(b.brandId(), b.name(), b.kind());
    }
}
