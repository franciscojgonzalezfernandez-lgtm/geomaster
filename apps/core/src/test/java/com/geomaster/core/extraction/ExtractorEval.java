package com.geomaster.core.extraction;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.ProvidersProperties;
import com.geomaster.core.providers.claude.AnthropicClients;
import com.geomaster.core.providers.claude.ClaudeAdapter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The paid extractor eval (extraction-analysis T9, REQ-21): runs the production extractor, with the
 * production config from {@code application.properties} (env overrides such as {@code EXTRACTOR_MODEL}
 * apply), over every answer of {@code dataset-v1.jsonl}, scores it with {@link EvalScorer} and fails
 * below precision 0.95 or recall 0.90. Writes {@code build/eval/extractor-report.{json,md}} and, in
 * GitHub Actions, the job summary.
 *
 * <p>Runs only through {@code ./gradlew :core:extractorEval} (sets {@code -DextractorEval=true}) with
 * {@code ANTHROPIC_API_KEY}; about 131 Haiku calls, well under CHF 0.10.
 *
 * <p>Output cache: each extraction is stored in {@code build/eval/cache/<fingerprint>.jsonl} by answer id
 * and answer hash. While the extractor fingerprint (prompt, schema, model, effort, thinking, max
 * tokens) is unchanged, a later run reuses those outputs for free, so a change that only touches
 * scoring, resolution or the report costs nothing. CI keeps the directory in the Actions cache.
 * {@code EXTRACTOR_EVAL_FRESH=true} ignores the cache and calls the model for every answer (the monthly
 * scheduled run does, to catch provider drift and measure run-to-run noise).
 */
@EnabledIfSystemProperty(named = "extractorEval", matches = "true")
class ExtractorEval {

    static final Path REPORT_JSON = Path.of("build/eval/extractor-report.json");
    static final Path REPORT_MD = Path.of("build/eval/extractor-report.md");
    static final Path CACHE_DIR = Path.of("build/eval/cache");
    static final JsonMapper JSON = JsonMapper.builder().build();

    /** One cached extractor output; reused only for the same answer id, answer text and fingerprint. */
    record CachedExtraction(String id, String answerSha256, List<ExtractedBrand> brands, int dropped) {}

    @Test
    void extractorMeetsPrecisionAndRecallOnDatasetV1() throws Exception {
        String key = System.getenv("ANTHROPIC_API_KEY");
        assertTrue(key != null && !key.isBlank(), "ANTHROPIC_API_KEY is required for the extractor eval");

        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        Binder binder = Binder.get(env);
        ExtractorProperties props = binder.bind("geomaster.extractor", ExtractorProperties.class).get();
        ProvidersProperties providers = binder.bind("geomaster.providers", ProvidersProperties.class).get();
        ExtractorPrompt prompt = ExtractorPrompt.current();
        Extractor extractor = new Extractor(new ClaudeAdapter(AnthropicClients.create(key, props.timeout())),
                props, prompt, new CostCalculator(providers));

        List<EvalScorer.Gold> gold = EvalDatasetBuilder.read(EvalDatasetBuilder.DATASET).stream().map(ExtractorEval::gold).toList();
        boolean fresh = "true".equalsIgnoreCase(System.getenv("EXTRACTOR_EVAL_FRESH"));
        Path cacheFile = CACHE_DIR.resolve(extractor.version().fingerprint() + ".jsonl");
        Map<String, CachedExtraction> cached = fresh ? Map.of() : readCache(cacheFile);
        Map<String, CachedExtraction> store = new ConcurrentHashMap<>(cached);
        AtomicInteger cacheHits = new AtomicInteger();
        Instant start = Instant.now();
        List<EvalScorer.AnswerScore> scores = new ArrayList<>();
        BigDecimal[] cost = {BigDecimal.ZERO};
        Semaphore permits = new Semaphore(props.concurrency());
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> fs = new ArrayList<>();
            for (EvalScorer.Gold g : gold) {
                fs.add(pool.submit(() -> {
                    permits.acquireUninterruptibly();
                    EvalScorer.AnswerScore s;
                    String answerSha = sha256(g.answer());
                    CachedExtraction hit = cached.get(g.id());
                    try {
                        if (hit != null && hit.answerSha256().equals(answerSha)) {
                            cacheHits.incrementAndGet();
                            s = EvalScorer.score(g, hit.brands(), hit.dropped());
                        } else {
                            Extractor.Extraction x = extractor.extract(g.answer());
                            add(cost, x.cost());
                            store.put(g.id(), new CachedExtraction(g.id(), answerSha, x.brands(), x.dropped()));
                            s = EvalScorer.score(g, x.brands(), x.dropped());
                        }
                    } catch (ExtractionException e) {
                        add(cost, e.cost());
                        s = EvalScorer.failed(g, e.reason() + ": " + e.getMessage());
                    } catch (RuntimeException e) {
                        s = EvalScorer.failed(g, e.toString());
                    } finally {
                        permits.release();
                    }
                    synchronized (scores) {
                        scores.add(s);
                    }
                }));
            }
            for (Future<?> f : fs) {
                f.get();
            }
        }
        scores.sort(java.util.Comparator.comparing(EvalScorer.AnswerScore::id));
        writeCache(cacheFile, store);
        Duration took = Duration.between(start, Instant.now());

        EvalScorer.Totals all = EvalScorer.total(scores);
        Map<String, EvalScorer.Totals> perLocale = EvalScorer.perLocale(scores);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("dataset", EvalDatasetBuilder.DATASET.toString());
        report.put("datasetSha256", sha256(EvalDatasetBuilder.DATASET));
        report.put("extractorVersion", extractor.version().version());
        report.put("extractorFingerprint", extractor.version().fingerprint());
        report.put("resolverVersion", MentionResolver.VERSION);
        report.put("model", props.model());
        report.put("costChf", cost[0]);
        report.put("cacheHits", cacheHits.get());
        report.put("freshRun", fresh);
        report.put("durationSeconds", took.toSeconds());
        report.put("thresholds", Map.of("precision", EvalScorer.MIN_PRECISION, "recall", EvalScorer.MIN_RECALL));
        report.put("passed", all.passes());
        report.put("overall", metrics(all));
        Map<String, Object> locales = new LinkedHashMap<>();
        perLocale.forEach((k, v) -> locales.put(k, metrics(v)));
        report.put("perLocale", locales);
        report.put("answers", scores);

        Files.createDirectories(REPORT_JSON.getParent());
        Files.writeString(REPORT_JSON, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        String md = markdown(report, all, perLocale, scores);
        Files.writeString(REPORT_MD, md);
        String summary = System.getenv("GITHUB_STEP_SUMMARY");
        if (summary != null && !summary.isBlank()) {
            Files.writeString(Path.of(summary), md, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        System.out.println(md);

        assertTrue(all.passes(), String.format(Locale.ROOT, "extractor eval below threshold: precision %.3f (min %.2f), recall %.3f (min %.2f); see %s",
                all.precision(), EvalScorer.MIN_PRECISION, all.recall(), EvalScorer.MIN_RECALL, REPORT_MD));
    }

    static EvalScorer.Gold gold(JsonNode r) {
        List<EvalScorer.GoldBrand> brands = new ArrayList<>();
        for (JsonNode b : r.get("brands")) {
            List<String> variants = new ArrayList<>();
            b.get("variants").forEach(v -> variants.add(v.asString()));
            brands.add(new EvalScorer.GoldBrand(b.get("name").asString(), List.copyOf(variants), b.get("sentiment").asString(),
                    b.get("recommended").asBoolean(), b.get("position").asInt()));
        }
        return new EvalScorer.Gold(r.get("id").asString(), r.get("locale").asString(), r.get("answer").asString(), List.copyOf(brands));
    }

    private static synchronized void add(BigDecimal[] total, CostCalculator.Cost c) {
        if (c != null) {
            total[0] = total[0].add(c.chf());
        }
    }

    private static Map<String, Object> metrics(EvalScorer.Totals t) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("answers", t.answers());
        m.put("failedExtractions", t.failed());
        m.put("truePositives", t.tp());
        m.put("falsePositives", t.fp());
        m.put("falseNegatives", t.fn());
        m.put("precision", round(t.precision()));
        m.put("recall", round(t.recall()));
        m.put("positionAccuracy", round(t.positionAccuracy()));
        m.put("sentimentAccuracy", round(t.sentimentAccuracy()));
        m.put("recommendedAccuracy", round(t.recommendedAccuracy()));
        m.put("groundingRejections", t.groundingRejections());
        m.put("citationOnlyExcluded", t.citationOnly());
        return m;
    }

    private static double round(double d) {
        return Math.round(d * 10_000) / 10_000.0;
    }

    private static String markdown(Map<String, Object> r, EvalScorer.Totals all, Map<String, EvalScorer.Totals> perLocale,
                                   List<EvalScorer.AnswerScore> scores) {
        StringBuilder sb = new StringBuilder();
        sb.append("## Extractor eval: ").append(all.passes() ? "passed" : "FAILED").append("\n\n");
        sb.append("Extractor `").append(r.get("extractorVersion")).append("` (").append(r.get("model"))
                .append("), resolver `").append(r.get("resolverVersion")).append("`, dataset `")
                .append(String.valueOf(r.get("datasetSha256")), 0, 12).append("`, cost CHF ").append(r.get("costChf"))
                .append(", ").append(r.get("durationSeconds")).append(" s, ").append(r.get("cacheHits"))
                .append(" of ").append(scores.size()).append(" extractions from cache").append(Boolean.TRUE.equals(r.get("freshRun")) ? " (fresh run)" : "")
                .append(".\n\n");
        sb.append("| Scope | Answers | Failed | Precision | Recall | Position | Sentiment | Recommended | TP | FP | FN |\n");
        sb.append("| --- | --: | --: | --: | --: | --: | --: | --: | --: | --: | --: |\n");
        row(sb, "**all** (gate P ≥ 0.95, R ≥ 0.90)", all);
        perLocale.forEach((k, v) -> row(sb, k.toUpperCase(Locale.ROOT), v));
        List<EvalScorer.AnswerScore> worst = scores.stream().filter(s -> s.fp() + s.fn() > 0 || s.error() != null)
                .sorted(java.util.Comparator.comparingInt((EvalScorer.AnswerScore s) -> s.fp() + s.fn()).reversed()).limit(25).toList();
        if (!worst.isEmpty()) {
            sb.append("\n### Answers with errors (top ").append(worst.size()).append(")\n\n| Id | Missed (FN) | Extra (FP) | Error |\n| --- | --- | --- | --- |\n");
            for (EvalScorer.AnswerScore s : worst) {
                sb.append("| ").append(s.id()).append(" | ").append(cell(s.falseNegatives())).append(" | ")
                        .append(cell(s.falsePositives())).append(" | ").append(s.error() == null ? "" : s.error().replace("|", "/")).append(" |\n");
            }
        }
        return sb.toString();
    }

    private static void row(StringBuilder sb, String scope, EvalScorer.Totals t) {
        sb.append(String.format(Locale.ROOT, "| %s | %d | %d | %.3f | %.3f | %.3f | %.3f | %.3f | %d | %d | %d |%n", scope,
                t.answers(), t.failed(), t.precision(), t.recall(), t.positionAccuracy(), t.sentimentAccuracy(),
                t.recommendedAccuracy(), t.tp(), t.fp(), t.fn()));
    }

    private static String cell(List<String> names) {
        return String.join(", ", names).replace("|", "/");
    }

    static Map<String, CachedExtraction> readCache(Path file) throws Exception {
        Map<String, CachedExtraction> m = new ConcurrentHashMap<>();
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file)) {
                if (!line.isBlank()) {
                    CachedExtraction c = JSON.readValue(line, CachedExtraction.class);
                    m.put(c.id(), c);
                }
            }
        }
        return m;
    }

    static void writeCache(Path file, Map<String, CachedExtraction> entries) throws Exception {
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        new java.util.TreeMap<>(entries).values().forEach(c -> sb.append(JSON.writeValueAsString(c)).append('\n'));
        Files.writeString(file, sb.toString());
    }

    static String sha256(String text) {
        return com.geomaster.core.scan.CacheKey.sha256(text);
    }

    private static String sha256(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
}
