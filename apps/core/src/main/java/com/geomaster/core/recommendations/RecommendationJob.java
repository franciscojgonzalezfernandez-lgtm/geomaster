package com.geomaster.core.recommendations;

import com.geomaster.core.recommendations.CandidateInput.Answer;
import com.geomaster.core.score.ScoreWindow;
import com.geomaster.core.score.Weights;
import com.geomaster.core.score.WindowLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns each analysed scan's window into recommendations (recommendations design steps 1–4 and 7).
 * The extraction poller calls {@link #runPending} after the score snapshots. One transaction per run
 * under a SKIP LOCKED row lock, so concurrent sweeps never double-generate (REQ-24); a failure only
 * marks the run for retry and never touches the scan or its score.
 *
 * <p>Text is the template placeholder ({@code source = template}): the web renders it from
 * {@code packages/i18n} by type and target (REQ-8). The agent writer replaces it (T4).
 */
public class RecommendationJob {

    private static final Logger log = LoggerFactory.getLogger(RecommendationJob.class);

    static final String TEMPLATE_TEXT = "{\"source\":\"template\",\"locales\":{}}";

    private final RecommendationRepository repo;
    private final RecommendationFactsRepository facts;
    private final WindowLoader windows;
    private final RecommendationProperties props;
    private final CandidateDetector detector;
    private final Ranker ranker;
    private final TransactionTemplate tx;
    private final JsonMapper json = JsonMapper.builder().build();

    public RecommendationJob(RecommendationRepository repo, RecommendationFactsRepository facts, WindowLoader windows,
                             RecommendationProperties props, Weights weights, TransactionTemplate tx) {
        this.repo = repo;
        this.facts = facts;
        this.windows = windows;
        this.props = props;
        this.detector = new CandidateDetector(props.thresholds());
        this.ranker = new Ranker(weights, props.maxCandidates());
        this.tx = tx;
    }

    /** Enqueue and run up to {@code limit} due runs; returns how many finished. */
    public int runPending(int limit) {
        if (!props.enabled()) {
            return 0;
        }
        repo.enqueue();
        int n = 0;
        for (RecommendationRepository.Run run : repo.due(props.maxAttempts(), limit)) {
            try {
                Boolean done = tx.execute(st -> generate(run));
                if (Boolean.TRUE.equals(done)) {
                    n++;
                }
            } catch (RuntimeException e) {
                log.warn("Recommendations for scan {} failed (attempt {}): {}", run.scanId(), run.attempts() + 1,
                        e.toString());
                tx.executeWithoutResult(st -> repo.fail(run, e.getClass().getSimpleName()));
            }
        }
        return n;
    }

    private boolean generate(RecommendationRepository.Run run) {
        if (!repo.lock(run, props.maxAttempts())) {
            return false;
        }
        ScoreWindow w = windows.endingAt(run.accountId(), run.scanId()).orElseThrow(
                () -> new IllegalStateException("scan " + run.scanId() + " is not an analysed scan"));
        RecommendationFactsRepository.Own own = facts.own(w);
        CandidateInput input = facts.input(w, own);
        if (!detector.sufficient(input)) {
            repo.finish(run, "skipped", "insufficient_data", 0, 0);
            return true;
        }
        List<Ranker.Ranked> ranked = ranker.rank(detector.detect(input), false);
        Map<UUID, Answer> byUnit = input.answers().stream()
                .collect(Collectors.toMap(Answer::unitId, Function.identity()));
        Map<UUID, String> texts = facts.answerTexts(run.accountId(),
                ranked.stream().flatMap(r -> r.candidate().support().stream()).distinct().toList());
        int written = 0;
        for (Ranker.Ranked r : ranked) {
            if (repo.merge(run, row(r, byUnit, texts, own))) {
                written++;
            }
        }
        repo.finish(run, "done", ranked.isEmpty() ? "no_candidates" : null, ranked.size(), written);
        return true;
    }

    RecommendationRepository.Row row(Ranker.Ranked r, Map<UUID, Answer> byUnit, Map<UUID, String> texts,
                                     RecommendationFactsRepository.Own own) {
        Candidate c = r.candidate();
        return new RecommendationRepository.Row(c.key(), c.type().id(), json.writeValueAsString(c.target()),
                c.locale(), r.priority(), r.label(), r.impact().name(), r.effort().name(), r.confidence().name(),
                r.range().low(), r.range().high(), json.writeValueAsString(affected(c, byUnit)),
                json.writeValueAsString(evidence(c, texts, own)), TEMPLATE_TEXT);
    }

    /** Affected answers per prompt × engine × language, with how many already name the own brand. */
    static Map<String, Object> affected(Candidate c, Map<UUID, Answer> byUnit) {
        record Cell(UUID promptId, String engine, String locale) {}
        Map<Cell, int[]> cells = new LinkedHashMap<>();
        int named = 0;
        for (UUID id : c.affected()) {
            Answer a = byUnit.get(id);
            int[] n = cells.computeIfAbsent(new Cell(a.promptId(), a.engine(), a.locale()), k -> new int[2]);
            n[0]++;
            if (a.ownNamed()) {
                n[1]++;
                named++;
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        cells.forEach((k, n) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("promptId", k.promptId().toString());
            m.put("engine", k.engine());
            m.put("locale", k.locale());
            m.put("answers", n[0]);
            m.put("ownNamed", n[1]);
            list.add(m);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("answers", c.affected().size());
        out.put("ownNamed", named);
        out.put("windowAnswers", c.windowAnswers());
        out.put("cells", list);
        return out;
    }

    /** Literal excerpts of the supporting answers around what the action is about (REQ-7 fallback). */
    List<Map<String, Object>> evidence(Candidate c, Map<UUID, String> texts, RecommendationFactsRepository.Own own) {
        List<String> needles = new ArrayList<>();
        for (String k : List.of("competitor", "brand", "domain")) {
            if (c.target().containsKey(k)) {
                needles.add(c.target().get(k));
            }
        }
        needles.add(own.name());
        needles.add(own.domain());
        List<Map<String, Object>> out = new ArrayList<>();
        for (UUID id : c.support()) {
            String quote = Excerpts.around(texts.get(id), needles, props.excerptChars());
            if (!quote.isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("unitId", id.toString());
                m.put("quote", quote);
                m.put("source", "excerpt");
                out.add(m);
            }
        }
        return out;
    }
}
