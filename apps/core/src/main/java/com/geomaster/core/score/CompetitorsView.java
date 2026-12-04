package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

/**
 * The Competitors view (dashboard REQ-5, REQ-7): for the own brand and every tracked competitor, the
 * mention rate and the share of voice with their 95 % intervals and the mean position among answers
 * that name it, overall and per engine and per language. Same window and filters as the score summary.
 */
public record CompetitorsView(
        @Schema(allowableValues = {"no_data", "scanning", "ready"}) String state,
        UUID windowEndScanId,
        ScoreSummaryView.Filters filters,
        int minAnswers,
        int answers,
        List<BrandRow> brands) {

    /** Figures for one slice of the window; {@code meanPosition} is null when no answer names the brand. */
    public record Figures(
            int answers,
            int mentions,
            ScoreSummaryView.EstimateView mentionRate,
            Double meanPosition,
            ScoreSummaryView.EstimateView share) {
    }

    /** {@code key} is the engine (openai, gemini, claude) or the language (en, de, fr, es). */
    public record Slice(String key, Figures figures) {
    }

    public record BrandRow(UUID brandId, String name,
                           @Schema(allowableValues = {"own", "competitor"}) String kind,
                           Figures overall,
                           List<Slice> byEngine,
                           List<Slice> byLocale) {
    }
}
