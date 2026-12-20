package com.geomaster.core.audit;

import com.geomaster.core.rag.RobotsTxt;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The six technical checks of the web audit (web-audit REQ-1, REQ-2), as pure functions over what
 * {@code WebAuditor} fetched. No network, no LLM. Bump {@link #VERSION} when a check or weight changes.
 */
public final class AuditChecks {

    public static final String VERSION = "audit-1";

    /** AI crawlers whose access to the home page is checked, in display order. */
    public static final List<String> AI_BOTS = List.of(
            "GPTBot", "OAI-SearchBot", "ChatGPT-User", "Google-Extended", "ClaudeBot", "Claude-SearchBot", "PerplexityBot");

    static final int MIN_WORDS = 150;

    /** JSON-LD types that describe the business or the site itself. */
    private static final Set<String> IDENTITY_TYPES = Set.of(
            "organization", "localbusiness", "website", "corporation", "sportsorganization", "educationalorganization",
            "sportsactivitylocation", "lodgingbusiness", "hotel", "restaurant", "foodestablishment", "store",
            "professionalservice", "medicalbusiness", "medicalclinic", "dentist", "legalservice", "attorney",
            "touristattraction", "travelagency", "skiresort", "healthandbeautybusiness", "homeandconstructionbusiness",
            "automotivebusiness", "financialservice", "realestateagent", "entertainmentbusiness");

    private static final Pattern JSON_LD = Pattern.compile(
            "<script[^>]*type\\s*=\\s*[\"']?application/ld\\+json[\"']?[^>]*>(.*?)</script\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern INVISIBLE = Pattern.compile(
            "<(script|style|noscript|template|svg|head)\\b[^>]*>.*?</\\1\\s*>|<!--.*?-->",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG = Pattern.compile("<[^>]*>", Pattern.DOTALL);
    private static final Pattern ENTITY = Pattern.compile("&(#\\d+|#x[0-9a-f]+|[a-z]+);", Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HREFLANG = Pattern.compile("hreflang\\s*=\\s*[\"']?([A-Za-z-]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern REL_ALTERNATE = Pattern.compile("rel\\s*=\\s*[\"']?[^\"'>]*\\balternate\\b", Pattern.CASE_INSENSITIVE);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private AuditChecks() {
    }

    public static AuditResult evaluate(AuditInput in) {
        RobotsTxt robots = robots(in.robots());
        List<AuditResult.Check> checks = List.of(
                aiBots(in.robots()),
                llmsTxt(in.llmsTxt()),
                structuredData(in.home()),
                sitemap(robots, in.sitemap()),
                contentWithoutJs(in.home()),
                hreflang(in.home(), in.locales()));
        double weights = 0;
        double earned = 0;
        for (AuditResult.Check c : checks) {
            if (c.outcome() != AuditResult.Outcome.NOT_APPLICABLE) {
                weights += c.weight();
                earned += c.weight() * c.fraction();
            }
        }
        double score = weights == 0 ? 0 : Math.round(1000.0 * earned / weights) / 10.0;
        return new AuditResult(VERSION, score, checks);
    }

    /** Rules for any crawler; only its {@code Sitemap:} lines are used. */
    private static RobotsTxt robots(AuditInput.Fetched f) {
        return robotsFor(f, "*");
    }

    /** RFC 9309: a 4xx (or no file) allows everything; a 5xx or an unreachable server disallows everything. */
    private static RobotsTxt robotsFor(AuditInput.Fetched f, String agent) {
        if (f.ok()) {
            return RobotsTxt.parse(f.body(), agent);
        }
        return f.status() / 100 == 4 ? RobotsTxt.allowAll() : RobotsTxt.disallowAll();
    }

    static AuditResult.Check aiBots(AuditInput.Fetched robotsFile) {
        List<String> blocked = new ArrayList<>();
        for (String bot : AI_BOTS) {
            if (!robotsFor(robotsFile, bot).allows("/")) {
                blocked.add(bot);
            }
        }
        double fraction = 1.0 - (double) blocked.size() / AI_BOTS.size();
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("robotsStatus", robotsFile.status());
        evidence.put("blocked", blocked);
        return check("ai_bots", 25, fraction, evidence);
    }

    static AuditResult.Check llmsTxt(AuditInput.Fetched f) {
        boolean text = f.contentType().startsWith("text/") || f.contentType().isEmpty();
        boolean ok = f.ok() && text && !f.body().isBlank() && !looksLikeHtml(f.body());
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("status", f.status());
        if (f.ok() && !ok) {
            evidence.put("problem", looksLikeHtml(f.body()) ? "html_page" : f.body().isBlank() ? "empty" : "wrong_type");
        }
        return check("llms_txt", 10, ok ? 1 : 0, evidence);
    }

    static AuditResult.Check structuredData(AuditInput.Fetched home) {
        Set<String> types = new TreeSet<>();
        int blocks = 0;
        int invalid = 0;
        Matcher m = JSON_LD.matcher(home.body());
        while (m.find()) {
            blocks++;
            try {
                collectTypes(JSON.readTree(m.group(1).strip()), types);
            } catch (JacksonException e) {
                invalid++;
            }
        }
        boolean identity = types.stream().anyMatch(t -> IDENTITY_TYPES.contains(t.toLowerCase(Locale.ROOT)));
        int valid = blocks - invalid;
        double fraction = valid == 0 ? 0 : identity ? 1 : 0.5;
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("blocks", blocks);
        evidence.put("invalid", invalid);
        evidence.put("types", List.copyOf(types));
        return check("structured_data", 20, fraction, evidence);
    }

    private static void collectTypes(JsonNode node, Set<String> types) {
        if (node.isArray()) {
            node.forEach(n -> collectTypes(n, types));
        } else if (node.isObject()) {
            JsonNode type = node.get("@type");
            if (type != null) {
                if (type.isArray()) {
                    type.forEach(t -> types.add(t.asString()));
                } else {
                    types.add(type.asString());
                }
            }
            JsonNode graph = node.get("@graph");
            if (graph != null) {
                collectTypes(graph, types);
            }
        }
    }

    static AuditResult.Check sitemap(RobotsTxt robots, AuditInput.Fetched sitemapXml) {
        Map<String, Object> evidence = new LinkedHashMap<>();
        if (!robots.sitemaps().isEmpty()) {
            evidence.put("source", "robots");
            evidence.put("urls", robots.sitemaps());
            return check("sitemap", 15, 1, evidence);
        }
        boolean ok = sitemapXml != null && sitemapXml.ok() && sitemapXml.contentType().contains("xml");
        evidence.put("source", "sitemap_xml");
        evidence.put("status", sitemapXml == null ? 0 : sitemapXml.status());
        return check("sitemap", 15, ok ? 1 : 0, evidence);
    }

    static AuditResult.Check contentWithoutJs(AuditInput.Fetched home) {
        int words = visibleWords(home.body());
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("words", words);
        evidence.put("minWords", MIN_WORDS);
        double fraction = Math.min(1.0, (double) words / MIN_WORDS);
        return check("content_without_js", 20, words >= MIN_WORDS ? 1 : fraction < 0.2 ? 0 : fraction, evidence);
    }

    static int visibleWords(String html) {
        String text = INVISIBLE.matcher(html).replaceAll(" ");
        text = TAG.matcher(text).replaceAll(" ");
        text = ENTITY.matcher(text).replaceAll(" ");
        int words = 0;
        for (String token : text.split("\\s+")) {
            if (token.codePoints().anyMatch(Character::isLetter)) {
                words++;
            }
        }
        return words;
    }

    static AuditResult.Check hreflang(AuditInput.Fetched home, List<String> locales) {
        Map<String, Object> evidence = new LinkedHashMap<>();
        Set<String> measured = new LinkedHashSet<>(locales);
        if (measured.size() < 2) {
            evidence.put("languages", List.copyOf(measured));
            return new AuditResult.Check("hreflang", 10, AuditResult.Outcome.NOT_APPLICABLE, 0, evidence);
        }
        Set<String> found = new TreeSet<>();
        Matcher links = LINK.matcher(home.body());
        while (links.find()) {
            String tag = links.group();
            Matcher lang = HREFLANG.matcher(tag);
            if (REL_ALTERNATE.matcher(tag).find() && lang.find()) {
                String code = lang.group(1).toLowerCase(Locale.ROOT);
                if (!code.equals("x-default")) {
                    found.add(code.split("-")[0]);
                }
            }
        }
        List<String> missing = measured.stream().filter(l -> !found.contains(l)).toList();
        evidence.put("found", List.copyOf(found));
        evidence.put("missing", missing);
        double fraction = 1.0 - (double) missing.size() / measured.size();
        return check("hreflang", 10, fraction, evidence);
    }

    private static boolean looksLikeHtml(String body) {
        String head = body.stripLeading().toLowerCase(Locale.ROOT);
        return head.startsWith("<!doctype html") || head.startsWith("<html");
    }

    private static AuditResult.Check check(String id, int weight, double fraction, Map<String, Object> evidence) {
        AuditResult.Outcome outcome = fraction >= 1 ? AuditResult.Outcome.PASS
                : fraction <= 0 ? AuditResult.Outcome.FAIL : AuditResult.Outcome.PARTIAL;
        return new AuditResult.Check(id, weight, outcome, Math.max(0, Math.min(1, fraction)), evidence);
    }
}
