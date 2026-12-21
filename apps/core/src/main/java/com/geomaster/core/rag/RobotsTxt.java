package com.geomaster.core.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code robots.txt} rules for one user agent (artifacts REQ-3), per RFC 9309: the group naming the
 * product token wins over {@code *}; the longest matching rule decides and {@code Allow} wins a tie;
 * {@code *} and a final {@code $} are wildcards. Also collects {@code Sitemap:} lines.
 */
public final class RobotsTxt {

    /** Product token matched against {@code User-agent} lines (case-insensitive). */
    public static final String PRODUCT = "geomaster-rag";

    private record Rule(boolean allow, String pattern) {}

    private final List<Rule> rules;
    private final List<String> sitemaps;

    private RobotsTxt(List<Rule> rules, List<String> sitemaps) {
        this.rules = rules;
        this.sitemaps = sitemaps;
    }

    /** No file or a 4xx answer: everything allowed (RFC 9309 §2.3.1.3). */
    public static RobotsTxt allowAll() {
        return new RobotsTxt(List.of(), List.of());
    }

    /** A 5xx answer or an unreachable server: everything disallowed (RFC 9309 §2.3.1.4). */
    public static RobotsTxt disallowAll() {
        return new RobotsTxt(List.of(new Rule(false, "/")), List.of());
    }

    public static RobotsTxt parse(String text) {
        return parse(text, PRODUCT);
    }

    /** Rules for {@code product} (matched case-insensitively), falling back to the {@code *} group. */
    public static RobotsTxt parse(String text, String product) {
        String token = product.toLowerCase(Locale.ROOT);
        List<Rule> mine = new ArrayList<>();
        List<Rule> star = new ArrayList<>();
        List<String> sitemaps = new ArrayList<>();
        boolean forMe = false;
        boolean forStar = false;
        boolean groupHasRules = false;
        boolean sawMyGroup = false;
        for (String raw : text.split("\\R")) {
            String line = raw.replaceFirst("#.*", "").strip();
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).strip();
            switch (key) {
                case "user-agent" -> {
                    if (groupHasRules) { // a new group starts
                        forMe = false;
                        forStar = false;
                        groupHasRules = false;
                    }
                    String agent = value.toLowerCase(Locale.ROOT);
                    if (agent.equals(token)) {
                        forMe = true;
                        sawMyGroup = true;
                    } else if (agent.equals("*")) {
                        forStar = true;
                    }
                }
                case "allow", "disallow" -> {
                    groupHasRules = true;
                    if (value.isEmpty()) {
                        continue; // "Disallow:" with no path allows everything
                    }
                    Rule rule = new Rule(key.equals("allow"), value);
                    if (forMe) {
                        mine.add(rule);
                    }
                    if (forStar) {
                        star.add(rule);
                    }
                }
                case "sitemap" -> {
                    if (!value.isEmpty()) {
                        sitemaps.add(value);
                    }
                }
                default -> { }
            }
        }
        return new RobotsTxt(List.copyOf(sawMyGroup ? mine : star), List.copyOf(sitemaps));
    }

    /** Whether {@code pathAndQuery} (starting with {@code /}) may be fetched. */
    public boolean allows(String pathAndQuery) {
        String path = pathAndQuery.isEmpty() ? "/" : pathAndQuery;
        Rule best = null;
        for (Rule r : rules) {
            if (matches(r.pattern(), path)) {
                if (best == null || r.pattern().length() > best.pattern().length()
                        || (r.pattern().length() == best.pattern().length() && r.allow())) {
                    best = r;
                }
            }
        }
        return best == null || best.allow();
    }

    public List<String> sitemaps() {
        return sitemaps;
    }

    static boolean matches(String pattern, String path) {
        boolean anchored = pattern.endsWith("$");
        String p = anchored ? pattern.substring(0, pattern.length() - 1) : pattern;
        StringBuilder regex = new StringBuilder();
        for (String part : p.split("\\*", -1)) {
            if (!regex.isEmpty()) {
                regex.append(".*");
            }
            regex.append(java.util.regex.Pattern.quote(part));
        }
        if (!anchored) {
            regex.append(".*");
        }
        return path.matches("(?s)" + regex);
    }
}
