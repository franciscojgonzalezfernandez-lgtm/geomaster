package com.geomaster.core.artifacts;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure checks that an artifact rests on what the generator was given (artifacts REQ-10..REQ-13): source
 * ids, JSON-LD shape, allowed {@code @type}s and facts found in the client's own chunks, and no run of
 * {@value #COPY_WORDS} consecutive words from a third-party chunk. Returns violations as short codes
 * ({@code unknown_source:c9}); an empty list means grounded.
 */
public final class GroundingCheck {

    public static final String OWN = "own";
    public static final String CITED = "cited";
    /** An evidence quote from an AI answer. */
    public static final String ANSWER = "answer";
    static final int COPY_WORDS = 12;
    /** Share of an FAQ answer's longer words that must occur in own chunks for it to count as present. */
    static final double ANSWER_COVERAGE = 0.6;
    /** Parts of an FAQPage; allowed whenever FAQPage is, since the page cannot be written without them. */
    static final Set<String> FAQ_PARTS = Set.of("Question", "Answer");
    private static final Set<String> TEXT_FACTS = Set.of("streetAddress", "postalCode", "addressLocality",
            "addressRegion", "address");
    private static final Set<String> PRICE_FACTS = Set.of("price", "lowPrice", "highPrice", "priceRange");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,'’]\\d+)*");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One input the model saw: a chunk ({@code c1}, own or cited) or an evidence quote ({@code e1}). */
    public record Given(String id, String kind, String url, String text) {
    }

    private GroundingCheck() {
    }

    /**
     * @param content       output already validated against the type's schema
     * @param crossLanguage own chunks are in another language (retriever fallback): FAQ answers in JSON-LD
     *                      are then held to their numbers only, not to word coverage
     */
    public static List<String> check(ArtifactType type, JsonNode content, List<Given> given, String brand,
                                     String domain, List<String> allowedSchemaTypes, boolean crossLanguage) {
        Set<String> violations = new LinkedHashSet<>();
        Set<String> ids = new HashSet<>();
        Set<String> citedUrls = new HashSet<>();
        StringBuilder own = new StringBuilder();
        for (Given g : given) {
            ids.add(g.id());
            if (CITED.equals(g.kind())) {
                citedUrls.add(g.url());
            } else if (OWN.equals(g.kind())) {
                own.append(normalise(g.text())).append('\n');
            }
        }
        sources(content, "", ids, violations);
        for (JsonNode s : content.path("sourcesToEarn")) {
            if (!citedUrls.contains(s.path("url").asString(""))) {
                violations.add("unknown_url:" + shorten(s.path("url").asString("")));
            }
        }
        JsonNode written = content;
        if (type == ArtifactType.SCHEMA) {
            written = jsonLd(content.path("jsonld").asString(""), violations);
            if (written == null) {
                return List.copyOf(violations);
            }
            Set<String> allowed = new HashSet<>(allowedSchemaTypes);
            if (allowed.contains("FAQPage")) {
                allowed.addAll(FAQ_PARTS);
            }
            facts(written, new Facts(own.toString(), numbers(own), normalise(brand), domain, allowed, crossLanguage),
                    violations);
        }
        List<String> texts = new ArrayList<>();
        strings(written, texts);
        for (Given g : given) {
            if (CITED.equals(g.kind()) && copies(texts, g.text())) {
                violations.add("copied_text:" + g.id());
            }
        }
        return List.copyOf(violations);
    }

    /** Every {@code sources} array names at least one id, and only ids that were given (REQ-10, REQ-11). */
    private static void sources(JsonNode n, String path, Set<String> ids, Set<String> violations) {
        if (n.isArray()) {
            for (int i = 0; i < n.size(); i++) {
                sources(n.get(i), path + "[" + i + "]", ids, violations);
            }
            return;
        }
        if (!n.isObject()) {
            return;
        }
        for (Map.Entry<String, JsonNode> e : n.properties()) {
            if (!"sources".equals(e.getKey())) {
                sources(e.getValue(), path.isEmpty() ? e.getKey() : path + "." + e.getKey(), ids, violations);
                continue;
            }
            if (e.getValue().isEmpty()) {
                violations.add("missing_sources:" + (path.isEmpty() ? "root" : path));
            }
            for (JsonNode id : e.getValue()) {
                if (!ids.contains(id.asString(""))) {
                    violations.add("unknown_source:" + shorten(id.asString("")));
                }
            }
        }
    }

    private static JsonNode jsonLd(String text, Set<String> violations) {
        JsonNode ld;
        try {
            ld = JSON.readTree(text);
        } catch (JacksonException e) {
            ld = null;
        }
        if (ld == null || !ld.isObject()) {
            violations.add("jsonld_not_an_object");
            return null;
        }
        if (!ld.has("@type") && !ld.has("@graph")) {
            violations.add("jsonld_without_type");
        }
        return ld;
    }

    private record Facts(String own, Set<String> ownNumbers, String brand, String domain, Set<String> allowedTypes,
                         boolean crossLanguage) {
    }

    /** Allowed {@code @type}s everywhere; name, URL, address, prices and FAQ answers found in own chunks (REQ-12). */
    private static void facts(JsonNode n, Facts f, Set<String> violations) {
        if (n.isArray()) {
            n.forEach(child -> facts(child, f, violations));
            return;
        }
        if (!n.isObject()) {
            return;
        }
        List<String> types = new ArrayList<>();
        JsonNode type = n.path("@type");
        for (JsonNode t : type.isArray() ? type : List.of(type)) {
            if (t.isString()) {
                types.add(t.asString());
            }
        }
        types.stream().filter(t -> !f.allowedTypes().contains(t)).forEach(t -> violations.add("type_not_allowed:" + shorten(t)));
        for (Map.Entry<String, JsonNode> e : n.properties()) {
            String key = e.getKey();
            JsonNode v = e.getValue();
            if (v.isContainer()) {
                facts(v, f, violations);
                continue;
            }
            String value = v.asString("");
            boolean grounded = switch (key) {
                case "name" -> types.contains("Question") || normalise(value).equals(f.brand()) || f.own().contains(normalise(value));
                case "url" -> onDomain(value, f.domain()) || f.own().contains(normalise(value));
                case "text" -> !types.contains("Answer") || answerPresent(value, f);
                default -> {
                    if (PRICE_FACTS.contains(key)) {
                        yield f.ownNumbers().containsAll(numbers(value));
                    }
                    yield !TEXT_FACTS.contains(key) || f.own().contains(normalise(value));
                }
            };
            if (!grounded) {
                violations.add("ungrounded_fact:" + key + "=" + shorten(value));
            }
        }
    }

    /** Every number of the answer is in own chunks, and so are most of its longer words. */
    private static boolean answerPresent(String answer, Facts f) {
        if (!f.ownNumbers().containsAll(numbers(answer))) {
            return false;
        }
        if (f.crossLanguage()) {
            return true;
        }
        Set<String> ownWords = new HashSet<>(words(f.own()));
        Set<String> longer = new HashSet<>(words(answer));
        longer.removeIf(w -> w.length() < 4);
        long found = longer.stream().filter(ownWords::contains).count();
        return longer.isEmpty() || found >= ANSWER_COVERAGE * longer.size();
    }

    private static boolean onDomain(String url, String domain) {
        try {
            String host = URI.create(url.strip()).getHost();
            String d = domain.toLowerCase(Locale.ROOT);
            return host != null && (host.equalsIgnoreCase(d) || host.toLowerCase(Locale.ROOT).endsWith("." + d));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** True when a text shares {@value #COPY_WORDS} consecutive words with the chunk (REQ-13). */
    private static boolean copies(List<String> texts, String chunk) {
        Set<String> runs = new HashSet<>(runs(chunk));
        return !runs.isEmpty() && texts.stream().anyMatch(t -> runs(t).stream().anyMatch(runs::contains));
    }

    private static List<String> runs(String text) {
        List<String> w = words(text);
        List<String> out = new ArrayList<>();
        for (int i = 0; i + COPY_WORDS <= w.size(); i++) {
            out.add(String.join(" ", w.subList(i, i + COPY_WORDS)));
        }
        return out;
    }

    private static void strings(JsonNode n, List<String> out) {
        if (n.isString()) {
            out.add(n.asString());
        } else {
            n.forEach(child -> strings(child, out));
        }
    }

    static List<String> words(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(normalise(text));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    /** Numbers as written, without thousands marks and trailing zero decimals: {@code 1'250.00} → {@code 1250}. */
    static Set<String> numbers(CharSequence text) {
        Set<String> out = new HashSet<>();
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            String n = m.group().replaceAll("['’]", "").replace(',', '.');
            out.add(n.contains(".") ? n.replaceAll("\\.?0+$", "") : n);
        }
        return out;
    }

    private static String normalise(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ").strip();
    }

    private static String shorten(String s) {
        return s.length() <= 80 ? s : s.substring(0, 80) + "…";
    }
}
