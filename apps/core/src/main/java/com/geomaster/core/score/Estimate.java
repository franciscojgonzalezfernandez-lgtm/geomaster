package com.geomaster.core.score;

/**
 * One figure with its 95 % interval, in percent (0–100), and the denominator it rests on
 * (geo-score REQ-4). {@code value}, {@code low} and {@code high} are null when {@code n} is 0. A figure
 * below {@link #MIN_N} is computed and stored but flagged insufficient; the API then hides the value.
 */
public record Estimate(Double value, Double low, Double high, int n, boolean sufficient) {

    /** PRD measurement rules: a breakdown with fewer than 30 answers shows "insufficient data". */
    public static final int MIN_N = 30;

    public static Estimate empty() {
        return new Estimate(null, null, null, 0, false);
    }

    public static Estimate of(double value, double low, double high, int n) {
        return new Estimate(value, low, high, n, n >= MIN_N);
    }
}
