package com.geomaster.core.score;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The project's GEO Score summary for the Overview (geo-score REQ-12, REQ-13). Percentages are
 * rounded to one decimal; an insufficient figure (n below {@code minAnswers}) has no value, low or
 * high. With state {@code no_data} or {@code scanning} every figure is empty.
 */
public record ScoreSummaryView(
        @Schema(allowableValues = {"no_data", "scanning", "ready"}) String state,
        UUID windowEndScanId,
        String formulaVersion,
        List<WindowScan> window,
        Filters filters,
        int answers,
        int answersWithoutData,
        int minAnswers,
        EstimateView score,
        List<AxisView> axes,
        List<EngineView> engines,
        List<BrandShareView> shareOfVoice,
        int untrackedMentions,
        Versions versions) {

    public record WindowScan(UUID scanId, OffsetDateTime finishedAt,
                             @Schema(allowableValues = {"completed", "partial"}) String status) {
    }

    public record Filters(String engine, String locale, String topic) {
    }

    /** An estimate with its 95 % interval; value, low and high are null when not sufficient. */
    public record EstimateView(Double value, Double low, Double high, int n, boolean sufficient) {
    }

    public record AxisView(
            @Schema(allowableValues = {"presence", "prominence", "share_of_voice", "authority", "technical"}) String axis,
            double weight,
            @Schema(allowableValues = {"ok", "insufficient", "pending"}) String status,
            EstimateView estimate) {
    }

    public record EngineView(@Schema(allowableValues = {"openai", "gemini", "claude"}) String engine, String model,
                             int answers, int hits, EstimateView presence) {
    }

    public record BrandShareView(UUID brandId, String name, @Schema(allowableValues = {"own", "competitor"}) String kind,
                                 int mentions, EstimateView share) {
    }

    public record Versions(String formula, String extractor, String resolver, Map<String, String> models) {
    }
}
