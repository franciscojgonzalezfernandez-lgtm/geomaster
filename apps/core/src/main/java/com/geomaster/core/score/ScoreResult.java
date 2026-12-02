package com.geomaster.core.score;

import java.util.List;
import java.util.UUID;

/**
 * Output of {@link ScoreCalculator} for one window and one set of filters (geo-score REQ-2..REQ-7).
 * All figures are percentages, unrounded; the API rounds for display.
 */
public record ScoreResult(
        String formulaVersion,
        int answers,
        Estimate score,
        List<AxisResult> axes,
        List<EngineResult> engines,
        List<BrandShare> brands,
        int untrackedMentions,
        long seed) {

    public enum Status { OK, INSUFFICIENT, PENDING }

    /** @param weight the weight applied in this result (rescaled without T) */
    public record AxisResult(Axis axis, double weight, Status status, Estimate estimate) {
    }

    /** Per engine: answers, answers naming the own brand, and presence with its Wilson interval. */
    public record EngineResult(String engine, int answers, int hits, Estimate presence) {
    }

    /** Share of voice of one tracked brand among own + competitor mentions. */
    public record BrandShare(UUID brandId, boolean own, int mentions, Estimate share) {
    }

    public AxisResult axis(Axis axis) {
        return axes.stream().filter(a -> a.axis() == axis).findFirst().orElseThrow();
    }
}
