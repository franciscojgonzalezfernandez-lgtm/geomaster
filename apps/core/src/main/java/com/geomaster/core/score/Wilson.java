package com.geomaster.core.score;

/** Wilson score interval for a proportion (geo-score REQ-2), z = 1.96, returned in percent. */
public final class Wilson {

    static final double Z = 1.96;

    private Wilson() {
    }

    /** {@code successes} of {@code n} as an {@link Estimate}; {@link Estimate#empty()} when n is 0. */
    public static Estimate estimate(int successes, int n) {
        if (n < 0 || successes < 0 || successes > n) {
            throw new IllegalArgumentException("need 0 <= successes <= n, got " + successes + "/" + n);
        }
        if (n == 0) {
            return Estimate.empty();
        }
        double p = (double) successes / n;
        double z2 = Z * Z;
        double denom = 1 + z2 / n;
        double centre = (p + z2 / (2.0 * n)) / denom;
        double half = Z * Math.sqrt(p * (1 - p) / n + z2 / (4.0 * n * n)) / denom;
        // Exact bounds at the extremes, so 0/n starts at 0 and n/n ends at 100 despite rounding.
        double low = successes == 0 ? 0 : Math.max(0, centre - half);
        double high = successes == n ? 1 : Math.min(1, centre + half);
        return Estimate.of(100 * p, 100 * low, 100 * high, n);
    }
}
