package com.geomaster.core.rag;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure: page HTML to section chunks for the RAG index (artifacts REQ-4). Drops scripts, styles,
 * navigation, headers and footers; splits on {@code h1}–{@code h3}; merges sections shorter than
 * {@code minTokens} into the next and splits longer than {@code maxTokens} on paragraphs, then
 * sentences. The page language comes from {@code <html lang>}, else from stop words; a page in none
 * of EN, DE, FR, ES has no locale and is not indexed. Tokens are estimated as characters / 4.
 */
public final class Chunker {

    public record Chunk(int ord, String heading, String text, int tokens) {}

    /** {@code locale} is null when the page is in none of the measured languages. */
    public record ChunkedPage(String locale, String title, String contentHash, List<Chunk> chunks) {}

    static final Set<String> LOCALES = Set.of("en", "de", "fr", "es");

    private static final Pattern HIDDEN = Pattern.compile(
            "<(script|style|noscript|svg|template|iframe|nav|header|footer|form|button|select)\\b[^>]*>.*?</\\1\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern HEAD = Pattern.compile("<head\\b[^>]*>.*?</head\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TITLE = Pattern.compile("<title\\b[^>]*>(.*?)</title\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern LANG = Pattern.compile("<html\\b[^>]*\\blang\\s*=\\s*[\"']?([a-zA-Z]{2})", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEADING = Pattern.compile("<h([1-3])\\b[^>]*>(.*?)</h\\1\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern BLOCK = Pattern.compile("</?(p|div|li|ul|ol|tr|table|section|article|br|h[4-6])\\b[^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});");
    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+");
    private static final Pattern WORD = Pattern.compile("\\p{L}+");

    private static final Map<String, Set<String>> STOP_WORDS = Map.of(
            "en", Set.of("the", "and", "for", "with", "you", "your", "are", "this", "that", "from", "our", "is"),
            "de", Set.of("der", "die", "das", "und", "mit", "für", "ist", "nicht", "sie", "wir", "ein", "eine", "auf", "den"),
            "fr", Set.of("le", "la", "les", "et", "des", "pour", "avec", "est", "une", "vous", "nous", "dans", "du"),
            "es", Set.of("el", "los", "las", "y", "para", "con", "una", "por", "que", "del", "es", "en", "nuestro"));

    private final int minTokens;
    private final int maxTokens;

    public Chunker(int minTokens, int maxTokens) {
        if (minTokens < 1 || maxTokens <= minTokens) {
            throw new IllegalArgumentException("1 <= minTokens < maxTokens");
        }
        this.minTokens = minTokens;
        this.maxTokens = maxTokens;
    }

    public ChunkedPage chunk(String html) {
        Matcher t = TITLE.matcher(html);
        String title = t.find() ? clean(t.group(1)) : "";
        String body = HEAD.matcher(html).replaceAll(" ");
        body = HIDDEN.matcher(COMMENT.matcher(body).replaceAll(" ")).replaceAll(" ");

        List<String[]> sections = new ArrayList<>(); // {heading, text}
        Matcher h = HEADING.matcher(body);
        int start = 0;
        String heading = title.isEmpty() ? null : title;
        while (h.find()) {
            addSection(sections, heading, body.substring(start, h.start()));
            heading = clean(h.group(2));
            start = h.end();
        }
        addSection(sections, heading, body.substring(start));

        String all = String.join("\n", sections.stream().map(s -> s[1]).toList());
        String locale = detectLocale(html, all);
        return new ChunkedPage(locale, title, sha256(all), pack(sections));
    }

    private static void addSection(List<String[]> sections, String heading, String html) {
        String text = blocks(html);
        if (!text.isBlank()) {
            sections.add(new String[] {heading, text});
        }
    }

    /** Merge short sections forward, split long ones; number the result. */
    private List<Chunk> pack(List<String[]> sections) {
        List<Chunk> out = new ArrayList<>();
        String heading = null;
        StringBuilder buffer = new StringBuilder();
        for (String[] s : sections) {
            if (buffer.isEmpty()) {
                heading = s[0];
            }
            if (!buffer.isEmpty()) {
                buffer.append("\n");
            }
            buffer.append(s[1]);
            if (tokens(buffer) >= minTokens) {
                split(out, heading, buffer.toString());
                buffer.setLength(0);
            }
        }
        if (!buffer.isEmpty()) {
            if (!out.isEmpty() && tokens(buffer) < minTokens / 2
                    && out.getLast().tokens() + tokens(buffer) <= maxTokens) { // a short tail joins the last chunk
                Chunk last = out.removeLast();
                split(out, last.heading(), last.text() + "\n" + buffer);
            } else {
                split(out, heading, buffer.toString());
            }
        }
        List<Chunk> numbered = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            Chunk c = out.get(i);
            numbered.add(new Chunk(i, c.heading(), c.text(), c.tokens()));
        }
        return numbered;
    }

    private void split(List<Chunk> out, String heading, String text) {
        if (tokens(text) <= maxTokens) {
            out.add(new Chunk(0, heading, text.strip(), tokens(text)));
            return;
        }
        StringBuilder part = new StringBuilder();
        for (String unit : units(text)) {
            if (!part.isEmpty() && tokens(part) + tokens(unit) > maxTokens) {
                out.add(new Chunk(0, heading, part.toString().strip(), tokens(part)));
                part.setLength(0);
            }
            part.append(part.isEmpty() ? "" : "\n").append(unit);
        }
        if (!part.isEmpty()) {
            out.add(new Chunk(0, heading, part.toString().strip(), tokens(part)));
        }
    }

    /** Paragraphs, then sentences of long paragraphs, then hard cuts of long sentences. */
    private List<String> units(String text) {
        List<String> units = new ArrayList<>();
        int maxChars = maxTokens * 4;
        for (String paragraph : text.split("\n")) {
            for (String sentence : paragraph.length() > maxChars ? SENTENCE.split(paragraph) : new String[] {paragraph}) {
                for (int i = 0; i < sentence.length(); i += maxChars) {
                    units.add(sentence.substring(i, Math.min(sentence.length(), i + maxChars)));
                }
            }
        }
        return units;
    }

    static String detectLocale(String html, String text) {
        Matcher lang = LANG.matcher(html);
        if (lang.find()) {
            String l = lang.group(1).toLowerCase(Locale.ROOT);
            if (LOCALES.contains(l)) {
                return l;
            }
        }
        Map<String, Integer> hits = new java.util.HashMap<>();
        Matcher w = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (w.find()) {
            for (var e : STOP_WORDS.entrySet()) {
                if (e.getValue().contains(w.group())) {
                    hits.merge(e.getKey(), 1, Integer::sum);
                }
            }
        }
        return hits.entrySet().stream().filter(e -> e.getValue() >= 5)
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    /** Block tags become line breaks; inline tags spaces; entities decoded; blank lines dropped. */
    static String blocks(String html) {
        // Strip the remaining tags before splitting lines: a tag can span several lines.
        String s = TAG.matcher(BLOCK.matcher(html).replaceAll("\n")).replaceAll(" ");
        StringBuilder out = new StringBuilder();
        for (String line : s.split("\n")) {
            String c = clean(line);
            if (!c.isEmpty()) {
                out.append(out.isEmpty() ? "" : "\n").append(c);
            }
        }
        return out.toString();
    }

    static String clean(String fragment) {
        String s = TAG.matcher(fragment).replaceAll(" ");
        s = NUMERIC_ENTITY.matcher(s).replaceAll(m -> {
            try {
                int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                return Matcher.quoteReplacement(Character.isValidCodePoint(cp) ? Character.toString(cp) : " ");
            } catch (NumberFormatException e) {
                return " ";
            }
        });
        s = s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'").replace("&uuml;", "ü").replace("&ouml;", "ö")
                .replace("&auml;", "ä").replace("&eacute;", "é").replace("&egrave;", "è").replace("&amp;", "&");
        return s.replaceAll("\\s+", " ").strip();
    }

    private static int tokens(CharSequence s) {
        return (s.length() + 3) / 4;
    }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
