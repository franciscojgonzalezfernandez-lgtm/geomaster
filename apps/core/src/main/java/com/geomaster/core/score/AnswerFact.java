package com.geomaster.core.score;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * One answer with data (a done scan unit whose extraction is done), reduced to what the score needs
 * (geo-score design). Built by {@code AnswerFactRepository} (T2) from {@code scan_mention} and
 * {@code scan_citation}, after the resolver collapsed same-brand duplicates.
 *
 * @param ownPosition          1-based position of the own brand, or null when the answer does not name it
 * @param competitorsMentioned tracked competitor brands the answer names (each counts once)
 * @param untrackedMentions    brands named that the project does not track (not in share of voice)
 * @param hasCitations         the answer cites at least one URL
 * @param ownCited             one of its citations is classified {@code own}
 */
public record AnswerFact(
        UUID unitId,
        UUID scanId,
        UUID promptId,
        String locale,
        String topic,
        String engine,
        String modelVersion,
        Integer ownPosition,
        Set<UUID> competitorsMentioned,
        int untrackedMentions,
        boolean hasCitations,
        boolean ownCited) {

    public AnswerFact {
        Objects.requireNonNull(promptId, "promptId");
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(engine, "engine");
        competitorsMentioned = competitorsMentioned == null ? Set.of() : Set.copyOf(competitorsMentioned);
        if (ownPosition != null && ownPosition < 1) {
            throw new IllegalArgumentException("ownPosition must be >= 1");
        }
        if (ownCited && !hasCitations) {
            throw new IllegalArgumentException("ownCited needs hasCitations");
        }
    }

    public boolean ownMentioned() {
        return ownPosition != null;
    }

    /** PRD Prominence term for this answer, 0–1: max(0, 1 − (position − 1) ÷ 5). Only for own mentions. */
    double prominence() {
        return Math.max(0, 1 - (ownPosition - 1) / 5.0);
    }
}
