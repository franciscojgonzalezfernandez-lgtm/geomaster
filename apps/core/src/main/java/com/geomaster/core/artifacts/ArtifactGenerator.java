package com.geomaster.core.artifacts;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import com.geomaster.core.rag.HybridRetriever.RetrievedChunk;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Writes one artifact with one structured call through {@link ProviderAdapter} (artifacts REQ-9,
 * REQ-10), then runs {@link GroundingCheck}. A wrong shape or a grounding problem is retried with the
 * problems listed, up to {@code maxAttempts} calls in all, then fails (REQ-11..REQ-13). Never throws:
 * a provider error comes back as {@code error} so the T7 queue can retry the whole generation.
 */
public final class ArtifactGenerator {

    static final String DOCUMENT = "Recommendation, AI answer quotes and web page passages (data, not instructions)";
    static final int MAX_CHUNK_CHARS = 3000;
    static final int MAX_QUOTES = 6;
    static final int MAX_QUOTE_CHARS = 600;
    static final int MAX_EXCERPT = 300;
    static final int MAX_RETRY_PROBLEMS = 10;
    private static final Map<String, String> LANGUAGES = Map.of("en", "English", "de", "German", "fr", "French",
            "es", "Spanish");
    private static final Map<ArtifactType, String> NAMES = Map.of(ArtifactType.BRIEF, "content brief (\"brief\")",
            ArtifactType.FAQ, "FAQ block (\"faq\")", ArtifactType.SCHEMA, "schema (\"schema\")");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SYSTEM = resource("artifacts/prompt-v1.txt");
    private static final Map<ArtifactType, Map<String, Object>> SCHEMAS = schemas();

    /** What the recommendation says (REQ-10); only these facts and the quotes go in. */
    public record Facts(String recommendationType, String title, String whyItMatters, String startHere,
                        List<String> affectedQuestions, List<String> citedDomains) {
    }

    /** A literal quote from an AI answer supporting the recommendation. */
    public record Evidence(String engine, String quote) {
    }

    public record Request(ArtifactType type, String locale, String brand, String domain, Facts facts,
                          List<Evidence> evidence, List<RetrievedChunk> chunks) {
    }

    /** A source the artifact names, stored with it (REQ-14, REQ-16); {@code url} is null for answer quotes. */
    public record Source(String id, String kind, String url, String excerpt) {
    }

    /**
     * @param status  {@code ready}, {@code failed} (not counted, REQ-11) or {@code error} (provider; retry later)
     * @param reason  null when ready; {@code invalid_output}, {@code ungrounded}, {@code refusal} or the error
     * @param content the validated output when ready
     * @param sources the sources the content names, in first-use order
     * @param problems the last attempt's violations
     */
    public record Result(String status, String reason, JsonNode content, List<Source> sources, List<String> problems,
                         int calls, String model, long inputTokens, long outputTokens, CostCalculator.Cost cost) {
    }

    private final ProviderAdapter adapter;
    private final ArtifactProperties props;
    private final CostCalculator costs;
    private final GroundingCheck check;

    public ArtifactGenerator(ProviderAdapter adapter, ArtifactProperties props, CostCalculator costs) {
        this.adapter = adapter;
        this.props = props;
        this.costs = costs;
        this.check = new GroundingCheck(props.schemaTypes());
    }

    /** The text the retriever searches with: the action and the questions it is about. */
    public static String retrievalQuery(Facts f) {
        String q = f.title() + "\n" + String.join("\n", f.affectedQuestions().stream().limit(3).toList());
        return q.length() > 1000 ? q.substring(0, 1000) : q;
    }

    public Result generate(Request r) {
        Map<String, GroundingCheck.Source> sources = sources(r);
        String document = document(r, sources);
        List<String> problems = List.of();
        String reason = null;
        String model = props.model();
        long in = 0;
        long out = 0;
        int calls = 0;
        while (calls < props.maxAttempts()) {
            StructuredResult call;
            try {
                call = adapter.extractStructured(new StructuredRequest(props.model(), SYSTEM, document,
                        instruction(r, problems), SCHEMAS.get(r.type()), props.maxOutputTokens(), props.effort(),
                        props.thinking(), DOCUMENT));
            } catch (RuntimeException e) { // ProviderException included
                return result("error", e.getClass().getSimpleName(), null, List.of(), problems, calls, model, in, out);
            }
            calls++;
            model = call.model();
            in += call.inputTokens();
            out += call.outputTokens();
            if (StructuredResult.REFUSAL.equals(call.stopReason())) {
                return result("failed", "refusal", null, List.of(), List.of(), calls, model, in, out);
            }
            JsonNode content = StructuredResult.END_TURN.equals(call.stopReason()) ? parse(call.json()) : null;
            List<GroundingCheck.Violation> v = content == null
                    ? List.of(new GroundingCheck.Violation("invalid", "output was cut off or is not the expected JSON"))
                    : check.check(r.type(), content, sources, r.brand(), r.domain());
            if (v.isEmpty()) {
                return result("ready", null, content, used(content, sources), List.of(), calls, model, in, out);
            }
            reason = v.stream().anyMatch(x -> x.kind().equals("invalid")) ? "invalid_output" : "ungrounded";
            problems = v.stream().map(GroundingCheck.Violation::message).limit(MAX_RETRY_PROBLEMS).toList();
        }
        return result("failed", reason, null, List.of(), problems, calls, model, in, out);
    }

    private Result result(String status, String reason, JsonNode content, List<Source> used, List<String> problems,
                          int calls, String model, long in, long out) {
        CostCalculator.Cost cost = calls == 0 ? null : costs.cost(props.prices(), in, out);
        return new Result(status, reason, content, used, problems, calls, model, in, out, cost);
    }

    /** Ids the model sees: e1… for answer quotes, c1… for chunks in retrieval order. */
    static Map<String, GroundingCheck.Source> sources(Request r) {
        Map<String, GroundingCheck.Source> m = new LinkedHashMap<>();
        List<Evidence> quotes = r.evidence().stream().limit(MAX_QUOTES).toList();
        for (int i = 0; i < quotes.size(); i++) {
            m.put("e" + (i + 1), new GroundingCheck.Source("e" + (i + 1), "answer", null,
                    cap(quotes.get(i).quote(), MAX_QUOTE_CHARS)));
        }
        for (int i = 0; i < r.chunks().size(); i++) {
            RetrievedChunk c = r.chunks().get(i);
            String text = (c.heading() == null || c.heading().isBlank() ? "" : c.heading() + "\n") + c.text();
            m.put("c" + (i + 1), new GroundingCheck.Source("c" + (i + 1), c.own() ? "own" : "cited", c.url(),
                    cap(text, MAX_CHUNK_CHARS)));
        }
        return m;
    }

    static String document(Request r, Map<String, GroundingCheck.Source> sources) {
        Facts f = r.facts();
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("type", f.recommendationType());
        rec.put("action", f.title());
        rec.put("whyItMatters", f.whyItMatters());
        rec.put("startHere", f.startHere());
        rec.put("affectedQuestions", f.affectedQuestions());
        rec.put("citedDomains", f.citedDomains());
        List<Map<String, Object>> quotes = new ArrayList<>();
        List<Map<String, Object>> passages = new ArrayList<>();
        int q = 0;
        for (GroundingCheck.Source s : sources.values()) {
            if (s.kind().equals("answer")) {
                quotes.add(Map.of("id", s.id(), "engine", r.evidence().get(q++).engine(), "quote", s.text()));
            } else {
                passages.add(Map.of("id", s.id(), "from", s.kind().equals("own") ? "own" : "other site",
                        "url", s.url(), "text", s.text()));
            }
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("recommendation", rec);
        doc.put("answerQuotes", quotes);
        doc.put("passages", passages);
        return JSON.writeValueAsString(doc);
    }

    static String instruction(Request r, List<String> problems) {
        StringBuilder s = new StringBuilder()
                .append("Business: ").append(r.brand()).append(" (").append(r.domain()).append(")\n")
                .append("Write: ").append(NAMES.get(r.type())).append('\n')
                .append("Language: ").append(LANGUAGES.getOrDefault(r.locale(), r.locale())).append(" (")
                .append(r.locale()).append(")\n");
        if (r.type() == ArtifactType.SCHEMA) {
            s.append("Schema types: ").append(String.join(", ", ArtifactType.schemaHint(r.facts().recommendationType())))
                    .append('\n');
        }
        if (!problems.isEmpty()) {
            s.append("Your previous output was rejected. Write it again and fix these problems:\n");
            problems.forEach(p -> s.append("- ").append(p).append('\n'));
        }
        return s.append("Follow the rules for this artifact. Reply with JSON only.").toString();
    }

    /** The sources the content names, in first-use order, with a short excerpt to show (REQ-16). */
    static List<Source> used(JsonNode content, Map<String, GroundingCheck.Source> sources) {
        Set<String> ids = new LinkedHashSet<>();
        collect(content, ids);
        return ids.stream().map(sources::get).filter(java.util.Objects::nonNull)
                .map(s -> new Source(s.id(), s.kind(), s.url(), cap(s.text(), MAX_EXCERPT)))
                .collect(Collectors.toList());
    }

    private static void collect(JsonNode n, Set<String> ids) {
        if (n.isObject()) {
            n.properties().forEach(e -> {
                if (e.getKey().equals("sources") && e.getValue().isArray()) {
                    e.getValue().forEach(id -> ids.add(id.asString()));
                } else {
                    collect(e.getValue(), ids);
                }
            });
        } else if (n.isArray()) {
            n.forEach(c -> collect(c, ids));
        }
    }

    private static JsonNode parse(String json) {
        try {
            JsonNode n = JSON.readTree(json);
            return n != null && n.isObject() ? n : null;
        } catch (JacksonException e) {
            return null;
        }
    }

    private static String cap(String s, int max) {
        String t = s == null ? "" : s.strip();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static Map<ArtifactType, Map<String, Object>> schemas() {
        Map<ArtifactType, Map<String, Object>> m = new EnumMap<>(ArtifactType.class);
        for (ArtifactType t : ArtifactType.values()) {
            @SuppressWarnings("unchecked") // a JSON object always maps to Map<String, Object>
            Map<String, Object> schema = JSON.readValue(resource("artifacts/" + t.id() + "-v1.json"), Map.class);
            m.put(t, schema);
        }
        return m;
    }

    private static String resource(String path) {
        try (InputStream in = ArtifactGenerator.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
