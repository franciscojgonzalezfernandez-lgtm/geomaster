package com.geomaster.core.artifacts;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure checks on a generated artifact (artifacts REQ-10..REQ-13): the output has its type's shape,
 * every claim-bearing item names sources it was given, JSON-LD parses with allowed {@code @type}s
 * and facts found on the client's own pages, and nothing copies 12+ consecutive words of another
 * site. Each problem is a short sentence the generator can send back to the model on its retry.
 */
public final class GroundingCheck {

    /** A source the model was given: a chunk ({@code own}/{@code cited}) or an answer quote ({@code answer}). */
    public record Source(String id, String kind, String url, String text) {
    }

    /** {@code invalid} = wrong shape (REQ-11); {@code ungrounded} = sources, facts or copying (REQ-11..13). */
    public record Violation(String kind, String message) {
    }

    static final int COPY_WORDS = 12;
    static final int FAQ_MIN = 5;
    static final int FAQ_MAX = 10;
    static final int ANSWER_MAX_WORDS = 80;
    /** JSON-LD keys whose value must appear on the client's own pages as written. */
    static final Set<String> EXACT_FACTS = Set.of("name", "legalName", "alternateName", "email", "streetAddress",
            "postalCode", "addressLocality", "addressRegion", "priceCurrency");
    /**
     * The parts of an FAQPage: always allowed as nested types, and their {@code name} is free text (a
     * question), checked like any text: numbers only.
     */
    static final Set<String> FREE_NAME = Set.of("Question", "Answer");
    static final Set<String> URL_FACTS = Set.of("url", "sameAs", "@id", "logo", "image");
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{N}'’-]*|\\p{N}+");
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d'’.,]*\\d|\\d");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Set<String> schemaTypes;

    public GroundingCheck(List<String> schemaTypes) {
        this.schemaTypes = Set.copyOf(schemaTypes);
    }

    public List<Violation> check(ArtifactType type, JsonNode out, Map<String, Source> sources, String brand,
                                 String domain) {
        List<Violation> v = new ArrayList<>();
        switch (type) {
            case BRIEF -> brief(out, sources, v);
            case FAQ -> faq(out, sources, v);
            case SCHEMA -> schema(out, sources, brand, domain, v);
        }
        if (v.stream().noneMatch(x -> x.kind().equals("invalid"))) {
            copied(out, sources, v);
        }
        return v;
    }

    private static void brief(JsonNode out, Map<String, Source> sources, List<Violation> v) {
        for (String f : List.of("title", "audience", "searchIntent")) {
            if (text(out, f).isEmpty()) {
                v.add(invalid("brief." + f + " is empty"));
            }
        }
        claims(out.path("keyMessages"), "brief.keyMessages", 1, sources, v);
        JsonNode outline = out.path("outline");
        if (!outline.isArray() || outline.isEmpty()) {
            v.add(invalid("brief.outline needs at least one section"));
        }
        for (int i = 0; i < outline.size(); i++) {
            if (text(outline.get(i), "heading").isEmpty()) {
                v.add(invalid("brief.outline[" + i + "].heading is empty"));
            }
            claims(outline.get(i).path("points"), "brief.outline[" + i + "].points", 1, sources, v);
        }
        claims(out.path("facts"), "brief.facts", 0, sources, v);
        JsonNode earn = out.path("sourcesToEarn");
        for (int i = 0; i < earn.size(); i++) {
            String url = text(earn.get(i), "url");
            boolean cited = sources.values().stream().anyMatch(s -> "cited".equals(s.kind()) && url.equals(s.url()));
            if (!cited) {
                v.add(ungrounded("brief.sourcesToEarn[" + i + "].url is not one of the cited pages: " + url));
            }
        }
    }

    private static void faq(JsonNode out, Map<String, Source> sources, List<Violation> v) {
        JsonNode items = out.path("items");
        if (!items.isArray() || items.size() < FAQ_MIN || items.size() > FAQ_MAX) {
            v.add(invalid("faq.items needs " + FAQ_MIN + " to " + FAQ_MAX + " questions"));
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            JsonNode it = items.get(i);
            if (text(it, "question").isEmpty() || text(it, "answer").isEmpty()) {
                v.add(invalid("faq.items[" + i + "] needs a question and an answer"));
            } else if (words(text(it, "answer")).size() > ANSWER_MAX_WORDS) {
                v.add(invalid("faq.items[" + i + "].answer is over " + ANSWER_MAX_WORDS + " words"));
            }
            ids(it, "faq.items[" + i + "]", sources, v);
        }
    }

    private void schema(JsonNode out, Map<String, Source> sources, String brand, String domain, List<Violation> v) {
        JsonNode ld;
        try {
            ld = JSON.readTree(text(out, "jsonld"));
        } catch (JacksonException e) {
            v.add(invalid("schema.jsonld does not parse as JSON"));
            return;
        }
        if (ld == null || !(ld.isObject() || ld.isArray())) {
            v.add(invalid("schema.jsonld must be a JSON-LD object"));
            return;
        }
        ids(out, "schema", sources, v);
        StringBuilder own = new StringBuilder();
        Set<String> ownHosts = new HashSet<>();
        sources.values().stream().filter(s -> "own".equals(s.kind())).forEach(s -> {
            own.append(' ').append(s.text());
            ownHosts.add(host(s.url()));
        });
        if (own.isEmpty()) {
            v.add(ungrounded("schema needs facts from the client's own pages, and none were given"));
            return;
        }
        String ownText = norm(own.toString());
        String ownDigits = own.toString().replaceAll("\\D", "");
        Set<String> ownNumbers = numbers(own.toString());
        walk(ld, "", null, (parent, key, value) -> {
            String val = value.asString();
            boolean freeName = key.equals("name") && parent != null && FREE_NAME.contains(text(parent, "@type"));
            if (key.equals("@type")) {
                if (!schemaTypes.contains(val) && !FREE_NAME.contains(val)) {
                    v.add(ungrounded("schema @type " + val + " is not allowed"));
                }
            } else if (URL_FACTS.contains(key)) {
                String h = host(val);
                if (!(h.equals(domain) || h.endsWith("." + domain) || ownHosts.contains(h) || ownText.contains(norm(val)))) {
                    v.add(ungrounded("schema " + key + " is not on the client's own pages: " + val));
                }
            } else if (key.equals("telephone")) {
                String d = val.replaceAll("\\D", "");
                if (d.length() < 6 || !ownDigits.contains(d.substring(Math.max(0, d.length() - 9)))) {
                    v.add(ungrounded("schema telephone is not on the client's own pages: " + val));
                }
            } else if (EXACT_FACTS.contains(key) && !freeName) {
                if (!(norm(val).equals(norm(brand)) || ownText.contains(norm(val)))) {
                    v.add(ungrounded("schema " + key + " is not on the client's own pages: " + val));
                }
            } else if (!key.equals("@context")) {
                for (String n : numbers(val)) {
                    if (!ownNumbers.contains(n)) {
                        v.add(ungrounded("schema " + key + " has a number not on the client's own pages: " + n));
                    }
                }
            }
        });
    }

    /** REQ-13: no run of {@value #COPY_WORDS} words shared with a cited (third-party) chunk. */
    private static void copied(JsonNode out, Map<String, Source> sources, List<Violation> v) {
        Map<String, String> shingles = new java.util.HashMap<>();
        for (Source s : sources.values()) {
            if ("cited".equals(s.kind())) {
                List<String> w = words(s.text());
                for (int i = 0; i + COPY_WORDS <= w.size(); i++) {
                    shingles.putIfAbsent(String.join(" ", w.subList(i, i + COPY_WORDS)), s.id());
                }
            }
        }
        if (shingles.isEmpty()) {
            return;
        }
        JsonNode texts = out;
        if (out.has("jsonld")) {
            try {
                texts = JSON.readTree(text(out, "jsonld"));
            } catch (JacksonException e) {
                return;
            }
        }
        Set<String> reported = new HashSet<>();
        walk(texts, "", null, (parent, key, value) -> {
            List<String> w = words(value.asString());
            for (int i = 0; i + COPY_WORDS <= w.size(); i++) {
                String id = shingles.get(String.join(" ", w.subList(i, i + COPY_WORDS)));
                if (id != null && reported.add(id)) {
                    v.add(ungrounded("text copies " + COPY_WORDS + "+ words from " + id
                            + " (another site); rewrite it in your own words"));
                }
            }
        });
    }

    private static void claims(JsonNode arr, String path, int min, Map<String, Source> sources, List<Violation> v) {
        if (!arr.isArray() || arr.size() < min) {
            v.add(invalid(path + " needs at least " + min + " item(s)"));
            return;
        }
        for (int i = 0; i < arr.size(); i++) {
            if (text(arr.get(i), "text").isEmpty()) {
                v.add(invalid(path + "[" + i + "].text is empty"));
            }
            ids(arr.get(i), path + "[" + i + "]", sources, v);
        }
    }

    /** REQ-10/REQ-11: at least one source, each one given in the input. */
    private static void ids(JsonNode node, String path, Map<String, Source> sources, List<Violation> v) {
        JsonNode ids = node.path("sources");
        if (!ids.isArray() || ids.isEmpty()) {
            v.add(ungrounded(path + " names no source"));
            return;
        }
        for (JsonNode id : ids) {
            if (!id.isString() || !sources.containsKey(id.asString())) {
                v.add(ungrounded(path + " names unknown source " + id.asString()));
            }
        }
    }

    private interface Visitor {
        void visit(JsonNode parent, String key, JsonNode value);
    }

    /** Every string value with its object and key, skipping source id lists; array items take the array's key. */
    private static void walk(JsonNode n, String key, JsonNode parent, Visitor visit) {
        if (n.isString()) {
            visit.visit(parent, key, n);
        } else if (n.isArray() && !key.equals("sources")) {
            n.forEach(c -> walk(c, key, parent, visit));
        } else if (n.isObject()) {
            n.properties().forEach(e -> walk(e.getValue(), e.getKey(), n, visit));
        }
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = WORD.matcher(s.toLowerCase(Locale.ROOT));
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    /** Numbers as digit strings, so {@code 1'200}, {@code 1,200} and {@code 1200} compare equal. */
    static Set<String> numbers(String s) {
        Set<String> out = new HashSet<>();
        Matcher m = NUMBER.matcher(s);
        while (m.find()) {
            out.add(m.group().replaceAll("\\D", ""));
        }
        return out;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
    }

    private static String host(String url) {
        try {
            String h = URI.create(url.strip()).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode t = n == null ? null : n.get(field);
        return t != null && t.isString() ? t.asString().strip() : "";
    }

    private static Violation invalid(String m) {
        return new Violation("invalid", m);
    }

    private static Violation ungrounded(String m) {
        return new Violation("ungrounded", m);
    }
}
