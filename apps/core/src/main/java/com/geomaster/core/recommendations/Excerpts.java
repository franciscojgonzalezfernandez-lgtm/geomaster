package com.geomaster.core.recommendations;

import java.util.List;
import java.util.Locale;

/**
 * Literal excerpts of an answer for evidence (recommendations REQ-7): a slice of at most {@code chars}
 * characters around the first needle found, else the answer's opening. Never rewrites the text, so an
 * excerpt is always a verbatim substring of the answer.
 */
public final class Excerpts {

    private Excerpts() {
    }

    public static String around(String text, List<String> needles, int chars) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        int at = -1;
        int len = 0;
        for (String n : needles) {
            if (n == null || n.isBlank()) {
                continue;
            }
            int i = lower.indexOf(n.toLowerCase(Locale.ROOT));
            if (i >= 0) {
                at = i;
                len = n.length();
                break;
            }
        }
        int start = at < 0 ? 0 : Math.max(0, at + len / 2 - chars / 2);
        int end = Math.min(text.length(), start + chars);
        start = Math.max(0, end - chars);
        // Snap to word boundaries inside the slice so the excerpt does not start or end mid-word.
        if (start > 0) {
            int space = text.indexOf(' ', start);
            if (space >= 0 && space < (at < 0 ? end : at)) {
                start = space + 1;
            }
        }
        if (end < text.length()) {
            int space = text.lastIndexOf(' ', end);
            if (space > Math.max(start, at + len)) {
                end = space;
            }
        }
        return text.substring(start, end).strip();
    }
}
