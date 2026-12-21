package com.geomaster.core.recommendations;

import com.geomaster.core.budget.BudgetGuard;
import com.geomaster.core.recommendations.CandidateInput.Answer;
import com.geomaster.core.score.Estimate;
import com.geomaster.core.score.ScoreWindow;
import com.geomaster.core.score.Weights;
import com.geomaster.core.score.WindowLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns each analysed scan's window into recommendations (recommendations design steps 1–5 and 7).
 * The extraction poller calls {@link #runPending} after the score snapshots. One transaction per run
 * under a SKIP LOCKED row lock, so concurrent sweeps never double-generate (REQ-24); a failure only
 * marks the run for retry and never touches the scan or its score.
 *
 * <p>Rows are stored first with the template placeholder ({@code source = template}), which the web
 * renders from {@code packages/i18n} by type and target (REQ-8). Then, outside the row lock, one
 * agent call writes the top rows' text (REQ-6, REQ-7); when the writer is off, the budget guard
 * refuses, or the call fails, the template text stays and the failure is recorded (REQ-8, REQ-25).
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
    private final RecommendationWriter writer;
    private final BudgetGuard budget;
    private final AffectedPresence presence;
    private final JsonMapper json = JsonMapper.builder().build();

    /** What phase 1 hands to the agent call: the stored rows to write, best first. */
    record Generated(RecommendationFactsRepository.Own own, List<ToWrite> rows) {
    }

    record ToWrite(String key, RecommendationWriter.Item item, List<Map<String, Object>> evidence) {
    }

    /**
     * @param writer null when the agent is disabled (template text only)
     */
    public RecommendationJob(RecommendationRepository repo, RecommendationFactsRepository facts, WindowLoader windows,
                             RecommendationProperties props, Weights weights, TransactionTemplate tx,
                             RecommendationWriter writer, BudgetGuard budget, AffectedPresence presence) {
        this.presence = presence;
        this.writer = writer;
        this.budget = budget;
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
            Generated generated;
            try {
                generated = tx.execute(st -> generate(run));
            } catch (RuntimeException e) {
                log.warn("Recommendations for scan {} failed (attempt {}): {}", run.scanId(), run.attempts() + 1,
                        e.toString());
                tx.executeWithoutResult(st -> repo.fail(run, e.getClass().getSimpleName()));
                continue;
            }
            if (generated == null) {
                continue; // locked or finished by another sweep
            }
            n++;
            try {
                tx.executeWithoutResult(st -> verify(run));
            } catch (RuntimeException e) {
                log.warn("Verification for project {} failed: {}", run.projectId(), e.toString());
            }
            try {
                write(run, generated);
            } catch (RuntimeException e) {
                log.warn("Recommendation text for scan {} kept as template: {}", run.scanId(), e.toString());
                tx.executeWithoutResult(st -> repo.note(run, "agent_failed"));
            }
        }
        return n;
    }

    /** Phase 1, in one transaction under the run lock: rules, ranking, merge. Null when not ours. */
    private Generated generate(RecommendationRepository.Run run) {
        if (!repo.lock(run, props.maxAttempts())) {
            return null;
        }
        ScoreWindow w = windows.endingAt(run.accountId(), run.scanId()).orElseThrow(
                () -> new IllegalStateException("scan " + run.scanId() + " is not an analysed scan"));
        RecommendationFactsRepository.Own own = facts.own(w);
        CandidateInput input = facts.input(w, own);
        if (!detector.sufficient(input)) {
            repo.finish(run, "skipped", "insufficient_data", 0, 0);
            return new Generated(own, List.of());
        }
        List<Ranker.Ranked> ranked = ranker.rank(detector.detect(input), input.audited());
        Map<UUID, Answer> byUnit = input.answers().stream()
                .collect(Collectors.toMap(Answer::unitId, Function.identity()));
        Map<UUID, String> texts = facts.answerTexts(run.accountId(),
                ranked.stream().flatMap(r -> r.candidate().support().stream()).distinct().toList());
        Map<UUID, String> prompts = writer == null ? Map.of() : repo.promptTexts(run.accountId(),
                ranked.stream().flatMap(r -> r.candidate().promptIds().stream()).distinct().toList());
        List<ToWrite> toWrite = new ArrayList<>();
        int written = 0;
        for (Ranker.Ranked r : ranked) {
            List<Map<String, Object>> evidence = evidence(r.candidate(), texts, own);
            if (repo.merge(run, row(r, byUnit, evidence))) {
                written++;
                // Technical ones keep their per-check template: no answers for the agent to ground them in.
                if (r.candidate().type() != RecommendationType.TECHNICAL) {
                    toWrite.add(new ToWrite(r.key(), item(toWrite.size(), r, byUnit, evidence, prompts, own), evidence));
                }
            }
        }
        repo.finish(run, "done", ranked.isEmpty() ? "no_candidates" : null, ranked.size(), written);
        return new Generated(own, toWrite);
    }

    /**
     * Decides every done recommendation of the run's project with the scans analysed since it was
     * marked done (REQ-14): verified or no_impact, or still done while waiting for more answers.
     */
    void verify(RecommendationRepository.Run run) {
        for (RecommendationRepository.Done d : repo.awaitingVerification(run.accountId(), run.projectId())) {
            if (RecommendationType.TECHNICAL.id().equals(d.type())) {
                verifyTechnical(run, d);
                continue;
            }
            List<UUID> scans = repo.scansStartedAfter(run.accountId(), run.projectId(), d.doneAt(), Verifier.MAX_SCANS);
            if (scans.isEmpty()) {
                continue;
            }
            AffectedPresence.Count after = presence.over(run.accountId(), run.projectId(), scans, d.affected());
            Verifier.Decision v = Verifier.decide(d.hits0(), d.n0(), after.hits(), after.n(), scans.size());
            String status = switch (v.outcome()) {
                case VERIFIED -> "verified";
                case NO_IMPACT -> "no_impact";
                case WAIT -> "done";
            };
            repo.verification(run.accountId(), d.id(), status, json.writeValueAsString(verification(v, d, after)));
        }
    }

    /**
     * A technical recommendation is decided by the first web audit started after it was marked done
     * (web-audit REQ-9): verified when its check now passes (or no longer applies), no_impact otherwise.
     */
    private void verifyTechnical(RecommendationRepository.Run run, RecommendationRepository.Done d) {
        Optional<RecommendationRepository.Audit> audit = repo.auditStartedAfter(run.accountId(), run.projectId(), d.doneAt());
        if (audit.isEmpty()) {
            return;
        }
        String outcome = "fail";
        for (JsonNode c : json.readTree(audit.get().checks())) {
            if (c.path("id").asString().equals(d.check())) {
                outcome = c.path("outcome").asString();
            }
        }
        boolean fixed = outcome.equals("pass") || outcome.equals("not_applicable");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outcome", fixed ? "verified" : "no_impact");
        m.put("check", d.check());
        m.put("checkOutcome", outcome);
        m.put("auditId", audit.get().id().toString());
        m.put("scans", 0);
        m.put("decidedAt", Instant.now().toString());
        repo.verification(run.accountId(), d.id(), fixed ? "verified" : "no_impact", json.writeValueAsString(m));
    }

    static Map<String, Object> verification(Verifier.Decision v, RecommendationRepository.Done d,
                                            AffectedPresence.Count after) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("outcome", v.outcome() == Verifier.Outcome.WAIT ? "waiting" : v.outcome().name().toLowerCase(Locale.ROOT));
        m.put("before", side(d.hits0(), d.n0(), v.before()));
        m.put("after", side(after.hits(), after.n(), v.after()));
        m.put("diff", v.diff());
        m.put("diffLow", v.diffLow());
        m.put("diffHigh", v.diffHigh());
        m.put("scans", v.scans());
        m.put("decidedAt", v.outcome() == Verifier.Outcome.WAIT ? null : Instant.now().toString());
        return m;
    }

    private static Map<String, Object> side(int hits, int n, Estimate e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hits", hits);
        m.put("n", n);
        m.put("value", e.value());
        m.put("low", e.low());
        m.put("high", e.high());
        return m;
    }

    /** Phase 2, outside the lock: one agent call for the top rows, then their text in one transaction. */
    private void write(RecommendationRepository.Run run, Generated g) {
        if (writer == null || g.rows().isEmpty()) {
            return;
        }
        if (!budget.allowRecommendationWriting(run.accountId()).allowed()) {
            tx.executeWithoutResult(st -> repo.note(run, "budget_paused"));
            return;
        }
        List<ToWrite> top = g.rows().subList(0, Math.min(writer.props().maxWritten(), g.rows().size()));
        String locale = repo.ownerLocale(run.accountId());
        RecommendationWriter.Result result = writer.write(new RecommendationWriter.Request(g.own().name(),
                g.own().domain(), locale, top.stream().map(ToWrite::item).toList()));
        tx.executeWithoutResult(st -> {
            repo.recordCall(run, call(result, locale));
            if (!"ok".equals(result.outcome())) {
                repo.note(run, "agent_" + result.outcome());
                return;
            }
            for (ToWrite t : top) {
                RecommendationWriter.Written w = result.written().get(t.item().id());
                if (w != null) {
                    repo.writeText(run, t.key(), json.writeValueAsString(text(locale, w)),
                            json.writeValueAsString(evidence(w, t.evidence())));
                }
            }
        });
    }

    private RecommendationRepository.Call call(RecommendationWriter.Result r, String locale) {
        var p = writer.props();
        var c = r.call();
        return new RecommendationRepository.Call("write", locale, p.model(), c == null ? null : c.model(),
                c == null ? 0 : c.inputTokens(), c == null ? 0 : c.outputTokens(),
                r.cost() == null ? null : r.cost().chf(),
                r.cost() == null ? p.prices().version() : r.cost().priceVersion(),
                c == null ? 0 : c.latency().toMillis(), r.outcome());
    }

    static Map<String, Object> text(String locale, RecommendationWriter.Written w) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("title", w.title());
        t.put("whyItMatters", w.whyItMatters());
        t.put("startHere", w.startHere());
        t.put("assumptions", w.assumptions());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("source", "model");
        out.put("locales", Map.of(locale, t));
        return out;
    }

    /** The accepted model quote first, then the stored excerpts of the other supporting answers (REQ-7). */
    static List<Map<String, Object>> evidence(RecommendationWriter.Written w, List<Map<String, Object>> excerpts) {
        if (w.quote() == null) {
            return excerpts;
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("unitId", w.quoteUnit().toString());
        q.put("quote", w.quote());
        q.put("source", "model");
        out.add(q);
        excerpts.stream().filter(e -> !w.quoteUnit().toString().equals(e.get("unitId"))).forEach(out::add);
        return out;
    }

    /** The candidate as the agent sees it: numbers, up to 5 affected questions, the stored excerpts. */
    static RecommendationWriter.Item item(int index, Ranker.Ranked r, Map<UUID, Answer> byUnit,
                                         List<Map<String, Object>> evidence, Map<UUID, String> prompts,
                                         RecommendationFactsRepository.Own own) {
        Candidate c = r.candidate();
        record Key(UUID prompt, String engine) {}
        Map<Key, String> firstBrand = new LinkedHashMap<>();
        int named = 0;
        for (UUID id : c.affected()) {
            Answer a = byUnit.get(id);
            if (a.ownNamed()) {
                named++;
            }
            UUID rival = a.firstCompetitor();
            String first = rival != null ? a.competitorNames().get(rival) : a.ownNamed() ? own.name() : null;
            firstBrand.putIfAbsent(new Key(a.promptId(), a.engine()), first);
        }
        List<RecommendationWriter.AffectedPrompt> affected = firstBrand.entrySet().stream()
                .filter(e -> prompts.containsKey(e.getKey().prompt())).limit(5)
                .map(e -> new RecommendationWriter.AffectedPrompt(prompts.get(e.getKey().prompt()),
                        e.getKey().engine(), e.getValue()))
                .toList();
        List<RecommendationWriter.Excerpt> excerpts = evidence.stream()
                .map(e -> new RecommendationWriter.Excerpt(UUID.fromString((String) e.get("unitId")),
                        (String) e.get("quote")))
                .toList();
        return new RecommendationWriter.Item("c" + (index + 1), c.type().id(), c.target(), c.locale(),
                c.affected().size(), named, r.range().low(), r.range().high(), affected, excerpts);
    }

    RecommendationRepository.Row row(Ranker.Ranked r, Map<UUID, Answer> byUnit, List<Map<String, Object>> evidence) {
        Candidate c = r.candidate();
        return new RecommendationRepository.Row(c.key(), c.type().id(), json.writeValueAsString(c.target()),
                c.locale(), r.priority(), r.label(), r.impact().name(), r.effort().name(), r.confidence().name(),
                r.range().low(), r.range().high(), json.writeValueAsString(affected(c, byUnit)),
                json.writeValueAsString(evidence), TEMPLATE_TEXT);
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
