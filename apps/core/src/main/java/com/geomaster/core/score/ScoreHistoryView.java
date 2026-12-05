package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The project's GEO Score over time for the Overview's outlook chart (geo-score REQ-14, REQ-15).
 * One point per stored snapshot in time order; a marker at every point whose formula, extractor,
 * resolver or engine model differs from the previous point. Values are percentages rounded to one
 * decimal and absent when the point is insufficient.
 */
public record ScoreHistoryView(
        List<Point> points,
        List<Marker> markers,
        @Schema(description = "Months of history the plan allows; null = unlimited, 0 = latest point only")
        Integer historyMonths,
        @Schema(description = "True when older snapshots exist that the plan's history limit hides")
        boolean limitedByPlan,
        @Schema(description = "Expected score range if the open recommendations are done (current score plus their point ranges, capped at 100); null without them")
        Projection projection) {

    public record Point(UUID scanId, OffsetDateTime finishedAt, String formulaVersion,
                        Double value, Double low, Double high, int n, boolean sufficient) {
    }

    /** {@code at} is the index in {@code points} of the first point with the new versions. */
    public record Marker(int at, List<Change> changes) {
    }

    public record Change(
            @Schema(allowableValues = {"formula", "extractor", "resolver", "model"}) String kind,
            @Schema(allowableValues = {"openai", "gemini", "claude"}, description = "Set for kind model") String engine,
            String from,
            String to) {
    }

    public record Projection(int steps, double low, double high) {
    }
}
