package com.geomaster.core.rag;

import com.geomaster.core.providers.EmbeddingProvider;
import com.geomaster.core.providers.OpenAiEmbeddingProvider;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The retrieval eval that picks the embedding model (artifacts T2, REQ-8). Embeds the corpus
 * {@code chunks-v1.jsonl} and the labelled {@code queries-v1.jsonl} with each candidate, ranks with
 * vectors only and with the hybrid stand-in ({@link RetrievalScorer}), and writes
 * {@code build/eval/retrieval-report.{json,md}}. Rule (design.md): the cheapest model within 3 points of
 * the best hybrid recall@8 wins.
 *
 * <p>Runs only through {@code ./gradlew :core:retrievalEval} with {@code OPENAI_API_KEY}. The whole run
 * embeds about 60k tokens per model: well under CHF 0.01. Vectors are cached in
 * {@code build/eval/rag-cache} by model and text hash, so a rerun after a label change is free.
 */
@EnabledIfSystemProperty(named = "retrievalEval", matches = "true")
class RetrievalEval {

    static final Path CHUNKS = Path.of("src/eval/resources/rag/chunks-v1.jsonl");
    static final Path QUERIES = Path.of("src/eval/resources/rag/queries-v1.jsonl");
    static final Path CACHE = Path.of("build/eval/rag-cache");
    static final Path REPORT_JSON = Path.of("build/eval/retrieval-report.json");
    static final Path REPORT_MD = Path.of("build/eval/retrieval-report.md");
    static final JsonMapper JSON = JsonMapper.builder().build();

    /** Candidates in price order (USD per million input tokens, list price 2026-12). */
    record Candidate(String model, BigDecimal usdPerMillion) {}

    static final List<Candidate> CANDIDATES = List.of(
            new Candidate("text-embedding-3-small", new BigDecimal("0.02")),
            new Candidate("text-embedding-3-large", new BigDecimal("0.13")));

    record Raw(String id, String locale, String filter, String text, Set<String> relevant) {}

    @Test
    void pickTheEmbeddingModel() throws Exception {
        String key = System.getenv("OPENAI_API_KEY");
        assertTrue(key != null && !key.isBlank(), "OPENAI_API_KEY is required for the retrieval eval");
        List<JsonNode> chunkRows = Files.readAllLines(CHUNKS).stream().filter(l -> !l.isBlank()).map(JSON::readTree).toList();
        List<Raw> queries = Files.readAllLines(QUERIES).stream().filter(l -> !l.isBlank()).map(JSON::readTree)
                .map(n -> new Raw(n.get("id").asString(), n.get("locale").asString(),
                        n.get("filter").isNull() ? null : n.get("filter").asString(), n.get("query").asString(),
                        new LinkedHashSet<>(n.get("relevant").valueStream().map(JsonNode::asString).toList())))
                .toList();
        Set<String> ids = new LinkedHashSet<>(chunkRows.stream().map(n -> n.get("id").asString()).toList());
        assertEquals(chunkRows.size(), ids.size(), "chunk ids must be unique");
        queries.forEach(q -> assertTrue(ids.containsAll(q.relevant()), q.id() + " labels a chunk that is not in the corpus"));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("chunks", chunkRows.size());
        report.put("queries", queries.size());
        Map<String, Map<String, Object>> results = new LinkedHashMap<>();
        for (Candidate c : CANDIDATES) {
            EmbeddingProvider provider = new OpenAiEmbeddingProvider(OpenAIOkHttpClient.builder().apiKey(key)
                    .timeout(Duration.ofSeconds(60)).build(), c.model(), RagProperties.COLUMN_DIMENSIONS);
            long[] tokens = {0};
            Function<List<String>, List<float[]>> embed = texts -> cached(provider, texts, tokens);
            List<String> docTexts = chunkRows.stream().map(RetrievalEval::embeddingText).toList();
            List<float[]> docVectors = embed.apply(docTexts);
            List<RetrievalScorer.Doc> docs = new ArrayList<>();
            for (int i = 0; i < chunkRows.size(); i++) {
                JsonNode n = chunkRows.get(i);
                docs.add(new RetrievalScorer.Doc(n.get("id").asString(), n.get("locale").asString(), docTexts.get(i),
                        docVectors.get(i)));
            }
            List<float[]> queryVectors = embed.apply(queries.stream().map(Raw::text).toList());
            List<RetrievalScorer.Query> qs = new ArrayList<>();
            for (int i = 0; i < queries.size(); i++) {
                Raw r = queries.get(i);
                qs.add(new RetrievalScorer.Query(r.id(), r.locale(), r.filter(), r.text(), r.relevant(), queryVectors.get(i)));
            }
            Function<RetrievalScorer.Query, List<String>> vector = q -> RetrievalScorer.vectorRank(q, docs);
            Function<RetrievalScorer.Query, List<String>> hybrid = q -> RetrievalScorer.rrf(
                    List.of(RetrievalScorer.vectorRank(q, docs), RetrievalScorer.lexicalRank(q, docs)));
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("usdPerMillion", c.usdPerMillion());
            r.put("embeddedTokens", tokens[0]);
            r.put("vector", RetrievalScorer.score(qs, vector));
            r.put("hybrid", RetrievalScorer.score(qs, hybrid));
            Map<String, Object> byLocale = new LinkedHashMap<>();
            Map<String, Object> vectorByLocale = new LinkedHashMap<>();
            for (String l : List.of("en", "de", "es", "fr")) {
                List<RetrievalScorer.Query> inLocale = qs.stream().filter(q -> q.locale().equals(l)).toList();
                byLocale.put(l, RetrievalScorer.score(inLocale, hybrid));
                vectorByLocale.put(l, RetrievalScorer.score(inLocale, vector));
            }
            r.put("hybridByLocale", byLocale);
            r.put("vectorByLocale", vectorByLocale);
            List<String> misses = new ArrayList<>();
            for (RetrievalScorer.Query q : qs) {
                if (RetrievalScorer.recall(hybrid.apply(q), q.relevant(), 8) < 1) {
                    misses.add(q.id());
                }
            }
            r.put("hybridMisses", misses);
            results.put(c.model(), r);
        }
        double best = results.values().stream()
                .mapToDouble(r -> ((RetrievalScorer.Scores) r.get("hybrid")).recallAt8()).max().orElse(0);
        String chosen = CANDIDATES.stream()
                .filter(c -> ((RetrievalScorer.Scores) results.get(c.model()).get("hybrid")).recallAt8() >= best - 0.03)
                .findFirst().orElseThrow().model();
        report.put("results", results);
        report.put("chosen", chosen);
        Files.createDirectories(REPORT_JSON.getParent());
        Files.writeString(REPORT_JSON, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        Files.writeString(REPORT_MD, markdown(report, results, chosen));
        System.out.println(Files.readString(REPORT_MD));
    }

    /** What the index embeds: the heading line, then the chunk text (same as T4 will). */
    static String embeddingText(JsonNode chunk) {
        String heading = chunk.get("heading").isNull() ? "" : chunk.get("heading").asString();
        return heading.isBlank() ? chunk.get("text").asString() : heading + "\n" + chunk.get("text").asString();
    }

    private static List<float[]> cached(EmbeddingProvider provider, List<String> texts, long[] tokens) {
        try {
            Path file = CACHE.resolve(provider.model() + ".json");
            Map<String, float[]> cache = new HashMap<>();
            if (Files.exists(file)) {
                JSON.readTree(file.toFile()).properties().forEach(e -> {
                    float[] v = new float[e.getValue().size()];
                    for (int i = 0; i < v.length; i++) {
                        v[i] = e.getValue().get(i).floatValue();
                    }
                    cache.put(e.getKey(), v);
                });
            }
            List<String> missing = texts.stream().filter(t -> !cache.containsKey(sha(t))).distinct().toList();
            if (!missing.isEmpty()) {
                EmbeddingProvider.EmbeddingResult r = provider.embed(missing, EmbeddingProvider.Purpose.INDEX);
                tokens[0] += r.inputTokens();
                for (int i = 0; i < missing.size(); i++) {
                    cache.put(sha(missing.get(i)), r.vectors().get(i));
                }
                Files.createDirectories(CACHE);
                Files.writeString(file, JSON.writeValueAsString(cache));
            }
            return texts.stream().map(t -> cache.get(sha(t))).toList();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String sha(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String markdown(Map<String, Object> report, Map<String, Map<String, Object>> results, String chosen) {
        StringBuilder md = new StringBuilder("## Retrieval eval (artifacts T2)\n\n")
                .append(report.get("chunks")).append(" chunks, ").append(report.get("queries")).append(" queries.\n\n")
                .append("| Model | USD/M | Ranking | R@8 | R@3 | MRR | EN R@8 | DE R@8 | ES R@8 | FR R@8 (cross-language) |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|\n");
        results.forEach((model, r) -> {
            for (String ranking : List.of("vector", "hybrid")) {
                RetrievalScorer.Scores all = (RetrievalScorer.Scores) r.get(ranking);
                @SuppressWarnings("unchecked")
                Map<String, RetrievalScorer.Scores> l = (Map<String, RetrievalScorer.Scores>) r.get(ranking + "ByLocale");
                md.append("| ").append(model).append(" | ").append(r.get("usdPerMillion")).append(" | ").append(ranking)
                        .append(" | ").append(pct(all.recallAt8())).append(" | ").append(pct(all.recallAt3()))
                        .append(" | ").append(String.format("%.2f", all.mrr()))
                        .append(" | ").append(pct(l.get("en").recallAt8())).append(" | ").append(pct(l.get("de").recallAt8()))
                        .append(" | ").append(pct(l.get("es").recallAt8())).append(" | ").append(pct(l.get("fr").recallAt8()))
                        .append(" |\n");
            }
        });
        md.append("\nChosen (cheapest within 3 points of the best hybrid R@8): **").append(chosen).append("**\n\n");
        results.forEach((model, r) -> md.append("Misses (").append(model).append("): ").append(r.get("hybridMisses")).append("\n\n"));
        return md.toString();
    }

    private static String pct(double v) {
        return String.format("%.1f %%", v * 100);
    }
}
