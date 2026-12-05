package com.geomaster.core.recommendations;

import com.geomaster.core.score.Estimate;
import com.geomaster.core.score.Wilson;

/**
 * Decides whether a done recommendation moved its affected answers (recommendations REQ-13..REQ-15).
 * Pure: own-brand presence before (the baseline stored at {@code done}) against after (scans analysed
 * since, pooled), with a Newcombe hybrid-score 95 % interval for the difference built from the two
 * Wilson intervals. Above zero → {@code verified}; otherwise {@code no_impact}.
 */
public final class Verifier {

    /** Affected answers after {@code done} needed to decide on one scan. */
    public static final int MIN_AFTER = 10;
    /** Scans to pool before deciding with fewer answers. */
    public static final int MAX_SCANS = 3;

    public enum Outcome { VERIFIED, NO_IMPACT, WAIT }

    /**
     * @param before   presence over the affected answers at {@code done}, percent with interval
     * @param after    presence over the affected answers since, pooled
     * @param diff     after − before in points; null while waiting or without answers after
     * @param diffLow  lower end of the difference's 95 % interval
     * @param diffHigh upper end
     */
    public record Decision(Outcome outcome, Estimate before, Estimate after, Double diff, Double diffLow,
                           Double diffHigh, int scans) {
    }

    private Verifier() {
    }

    public static Decision decide(int hits0, int n0, int hits1, int n1, int scans) {
        Estimate before = Wilson.estimate(hits0, n0);
        Estimate after = Wilson.estimate(hits1, n1);
        if (n1 < MIN_AFTER && scans < MAX_SCANS) {
            return new Decision(Outcome.WAIT, before, after, null, null, null, scans);
        }
        if (n0 == 0 || n1 == 0) {
            return new Decision(Outcome.NO_IMPACT, before, after, null, null, null, scans);
        }
        double p0 = 100.0 * hits0 / n0;
        double p1 = 100.0 * hits1 / n1;
        double d = p1 - p0;
        double low = d - Math.sqrt(sq(p1 - after.low()) + sq(before.high() - p0));
        double high = d + Math.sqrt(sq(after.high() - p1) + sq(p0 - before.low()));
        Outcome o = low > 0 ? Outcome.VERIFIED : Outcome.NO_IMPACT;
        return new Decision(o, before, after, d, low, high, scans);
    }

    private static double sq(double v) {
        return v * v;
    }
}
