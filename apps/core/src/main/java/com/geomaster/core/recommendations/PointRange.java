package com.geomaster.core.recommendations;

import com.geomaster.core.score.Axis;
import com.geomaster.core.score.Weights;

/**
 * GEO Score points a candidate could add, low–high (recommendations REQ-3, design "Point range").
 * Low and high assume the action wins 25 % and 75 % of what it can reach; never a single ceiling.
 */
public final class PointRange {

    static final double LOW = 0.25;
    static final double HIGH = 0.75;

    private PointRange() {
    }

    /** A range in points, both ends rounded to 0.5. */
    public record Range(double low, double high) {

        public double midpoint() {
            return (low + high) / 2;
        }
    }

    /**
     * @param hasTechnical whether the score includes the technical axis (weights rescale without it)
     * @return the range, or null when its high end is below 0.5 (the candidate is dropped)
     */
    public static Range of(Candidate c, Weights weights, boolean hasTechnical) {
        double presence = c.windowAnswers() == 0 ? 0 : 100.0 * c.presenceReach() / c.windowAnswers();
        double reachable = weights.effective(Axis.PRESENCE, hasTechnical) * presence
                + (c.secondary() == null ? 0 : weights.effective(c.secondary(), hasTechnical) * c.secondaryGain());
        double low = half(reachable * LOW);
        double high = half(reachable * HIGH);
        return high < 0.5 ? null : new Range(low, high);
    }

    static double half(double v) {
        return Math.round(v * 2) / 2.0;
    }
}
