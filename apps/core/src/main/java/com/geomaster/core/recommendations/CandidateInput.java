package com.geomaster.core.recommendations;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the candidate rules read for one score window (recommendations REQ-2): every answer with data,
 * reduced to the facts the rules need. Built from stored mentions and citations; no model output.
 *
 * @param answers      the window's answers with data
 * @param ownDomain    the project's own domain
 * @param audited      whether the project has a successful web audit (the score then includes T)
 * @param technical    failed or partial checks of the latest web audit (web-audit REQ-9)
 */
public record CandidateInput(List<Answer> answers, String ownDomain, boolean audited, List<TechnicalCheck> technical) {

    public CandidateInput {
        answers = List.copyOf(answers);
        technical = List.copyOf(technical);
    }

    /** A window without a web audit. */
    public CandidateInput(List<Answer> answers, String ownDomain) {
        this(answers, ownDomain, false, List.of());
    }

    /**
     * A web audit check that did not pass.
     *
     * @param id    check id ({@code ai_bots}, {@code llms_txt}, …)
     * @param gain  points the technical axis (0–100) gains when the check passes
     */
    public record TechnicalCheck(String id, double gain) {
    }

    /** A cited domain and its class ({@code own}, {@code competitor}, {@code third_party}). */
    public record Cited(String domain, String cls) {
    }

    /**
     * One answer with data.
     *
     * @param ownPosition          1-based position of the own brand, null when absent
     * @param ownSentiment         sentiment of the own mention, null when absent
     * @param competitorPositions  tracked competitor id → its best position in the answer
     * @param competitorNames      tracked competitor id → name (for keys and text)
     * @param untracked            untracked brand names the answer mentions
     * @param citations            cited domains with their class
     */
    public record Answer(UUID unitId, UUID promptId, String topic, String locale, String engine,
                         Integer ownPosition, String ownSentiment, Map<UUID, Integer> competitorPositions,
                         Map<UUID, String> competitorNames, List<String> untracked, List<Cited> citations) {

        public Answer {
            competitorPositions = Map.copyOf(competitorPositions);
            competitorNames = Map.copyOf(competitorNames);
            untracked = List.copyOf(untracked);
            citations = List.copyOf(citations);
        }

        public boolean ownNamed() {
            return ownPosition != null;
        }

        /** The competitor named first, when one is named before the own brand (or the own brand is absent). */
        UUID firstCompetitor() {
            return competitorPositions.entrySet().stream()
                    .filter(e -> ownPosition == null || e.getValue() < ownPosition)
                    .min(Map.Entry.<UUID, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                    .map(Map.Entry::getKey).orElse(null);
        }

        boolean citesOwn() {
            return citations.stream().anyMatch(c -> "own".equals(c.cls()));
        }
    }
}
