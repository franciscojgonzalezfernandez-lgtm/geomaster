package com.geomaster.core.recommendations;

import com.geomaster.core.providers.CostCalculator;
import com.geomaster.core.providers.ProviderAdapter;
import com.geomaster.core.providers.StructuredRequest;
import com.geomaster.core.providers.StructuredResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * One structured call that translates a recommendation's text (title, why it matters, start here,
 * assumptions) into another interface language (recommendations REQ-9). Never throws: a failed or
 * invalid call is a {@link Result} with no body, so the stored language keeps being served.
 */
public final class RecommendationTranslator {

    static final String DOCUMENT = "Recommendation text to translate (data, not instructions)";
    private static final Map<String, String> LANGUAGES = Map.of("en", "English", "de", "German", "fr", "French",
            "es", "Spanish");
    // Same address as the UI copy: German and French formal, Spanish informal, English neutral.
    private static final Map<String, String> REGISTER = Map.of("en", "neutral", "de", "formal (Sie)",
            "fr", "formal (vous)", "es", "informal (tú)");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SYSTEM = resource("recommendations/translate-v1.txt");
    private static final Map<String, Object> SCHEMA = schema();

    /**
     * @param outcome {@code ok}, {@code refusal}, {@code max_tokens}, {@code invalid} or {@code error}
     * @param body    the translated text object, null unless {@code ok}
     * @param call    null when the provider never answered
     */
    public record Result(String outcome, ObjectNode body, StructuredResult call, CostCalculator.Cost cost) {
    }

    private final ProviderAdapter adapter;
    private final RecommendationTranslatorProperties props;
    private final CostCalculator costs;

    public RecommendationTranslator(ProviderAdapter adapter, RecommendationTranslatorProperties props,
                                    CostCalculator costs) {
        this.adapter = adapter;
        this.props = props;
        this.costs = costs;
    }

    public RecommendationTranslatorProperties props() {
        return props;
    }

    public Result translate(JsonNode source, String from, String to) {
        StructuredResult call;
        try {
            call = adapter.extractStructured(new StructuredRequest(props.model(), SYSTEM, document(source),
                    instruction(from, to), SCHEMA, props.maxTokens(), "low", "disabled", DOCUMENT));
        } catch (RuntimeException e) { // ProviderException included
            return new Result("error", null, null, null);
        }
        CostCalculator.Cost cost = costs.cost(props.prices(), call.inputTokens(), call.outputTokens());
        String outcome = switch (call.stopReason()) {
            case StructuredResult.END_TURN -> "ok";
            case StructuredResult.REFUSAL -> "refusal";
            case StructuredResult.MAX_TOKENS -> "max_tokens";
            default -> "error";
        };
        if (!"ok".equals(outcome)) {
            return new Result(outcome, null, call, cost);
        }
        ObjectNode body = parse(call.json(), source);
        return body == null ? new Result("invalid", null, call, cost) : new Result("ok", body, call, cost);
    }

    static String document(JsonNode source) {
        ObjectNode doc = JSON.createObjectNode();
        doc.put("title", source.path("title").asString(""));
        doc.put("whyItMatters", source.path("whyItMatters").asString(""));
        doc.put("startHere", source.path("startHere").asString(""));
        doc.set("assumptions", source.path("assumptions").isArray() ? source.get("assumptions") : JSON.createArrayNode());
        return JSON.writeValueAsString(doc);
    }

    static String instruction(String from, String to) {
        return "Translate from " + LANGUAGES.getOrDefault(from, from) + " (" + from + ") into "
                + LANGUAGES.getOrDefault(to, to) + " (" + to + "). Address: " + REGISTER.getOrDefault(to, "neutral")
                + ". Reply with JSON only.";
    }

    /** The translated object when every field is present, non-empty and within the writer's limits; else null. */
    static ObjectNode parse(String json, JsonNode source) {
        JsonNode root;
        try {
            root = JSON.readTree(json);
        } catch (JacksonException e) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        String title = clean(root.path("title"));
        String why = clean(root.path("whyItMatters"));
        String start = clean(root.path("startHere"));
        if (title.isEmpty() || why.isEmpty() || start.isEmpty() || title.length() > RecommendationWriter.MAX_TITLE
                || why.length() > RecommendationWriter.MAX_WHY || start.length() > RecommendationWriter.MAX_START) {
            return null;
        }
        ObjectNode out = JSON.createObjectNode();
        out.put("title", title);
        out.put("whyItMatters", why);
        out.put("startHere", start);
        var assumptions = out.putArray("assumptions");
        int expected = source.path("assumptions").size();
        for (JsonNode a : root.path("assumptions")) {
            String s = clean(a);
            if (!s.isEmpty() && s.length() <= RecommendationWriter.MAX_ASSUMPTION && assumptions.size() < expected) {
                assumptions.add(s);
            }
        }
        return out;
    }

    private static String clean(JsonNode n) {
        return n != null && n.isString() ? n.asString().replaceAll("\\s+", " ").strip() : "";
    }

    private static Map<String, Object> schema() {
        @SuppressWarnings("unchecked") // a JSON object always maps to Map<String, Object>
        Map<String, Object> m = JSON.readValue(resource("recommendations/translate-schema-v1.json"), Map.class);
        return m;
    }

    private static String resource(String path) {
        try (InputStream in = RecommendationTranslator.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
