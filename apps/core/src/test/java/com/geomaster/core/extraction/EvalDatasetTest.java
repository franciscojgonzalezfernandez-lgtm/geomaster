package com.geomaster.core.extraction;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shape and consistency of the extractor eval dataset v1 (extraction-analysis T8, REQ-20). Free and
 * always on, so a hand edit during review that breaks a label fails CI before T9's paid eval runs.
 */
class EvalDatasetTest {

    static final Set<String> LOCALES = Set.of("en", "de", "fr", "es");
    static final Set<String> SENTIMENTS = Set.of("positive", "neutral", "negative");

    @Test
    void datasetCoversFourLanguagesWithGroundedOrderedLabels() throws Exception {
        List<JsonNode> rows = EvalDatasetBuilder.read(EvalDatasetBuilder.DATASET);
        Set<String> promptIds = EvalDatasetBuilder.ids(EvalDatasetBuilder.PROMPTS);
        Map<String, Integer> perLocale = new HashMap<>();
        Set<String> seen = new HashSet<>();
        List<String> problems = new ArrayList<>();

        for (JsonNode r : rows) {
            String id = r.get("id").asString();
            String locale = r.get("locale").asString();
            if (!seen.add(id)) {
                problems.add(id + ": duplicate id");
            }
            if (!promptIds.contains(id) || !LOCALES.contains(locale)) {
                problems.add(id + ": unknown id or locale");
            }
            perLocale.merge(locale, 1, Integer::sum);
            if (!r.path("reviewed").asBoolean(false)) {
                problems.add(id + ": not reviewed by the owner yet (src/eval/review/review_page.py)");
            }
            String text = MatchText.fold(r.get("answer").asString());
            if (text.isBlank()) {
                problems.add(id + ": empty answer");
            }

            int previous = -1;
            int expected = 1;
            Set<String> names = new HashSet<>();
            for (JsonNode b : r.get("brands")) {
                String name = b.get("name").asString();
                if (!names.add(MatchText.fold(name))) {
                    problems.add(id + ": brand listed twice: " + name);
                }
                if (b.get("position").asInt() != expected++) {
                    problems.add(id + ": positions must be 1..n in order: " + name);
                }
                if (!SENTIMENTS.contains(b.get("sentiment").asString())) {
                    problems.add(id + ": bad sentiment for " + name);
                }
                int first = PositionLocator.firstWord(text, MatchText.fold(name));
                if (first == PositionLocator.ABSENT) {
                    problems.add(id + ": name not in answer: " + name);
                }
                for (JsonNode v : b.get("variants")) {
                    int at = PositionLocator.firstWord(text, MatchText.fold(v.asString()));
                    if (at == PositionLocator.ABSENT) {
                        problems.add(id + ": variant not in answer: " + v.asString());
                    } else {
                        first = PositionLocator.earliest(first, at);
                    }
                }
                if (first != PositionLocator.ABSENT && first < previous) { // ties allowed: a short name inside a longer one ("Facebook" in "Facebook Marketplace")
                    problems.add(id + ": " + name + " appears before the brand ranked above it");
                }
                previous = Math.max(previous, first);
            }
        }

        assertTrue(problems.isEmpty(), String.join("\n", problems));
        for (String locale : LOCALES) {
            assertTrue(perLocale.getOrDefault(locale, 0) >= 30, locale + " has " + perLocale.getOrDefault(locale, 0) + " answers");
        }
        assertEquals(rows.size(), seen.size());
    }
}
