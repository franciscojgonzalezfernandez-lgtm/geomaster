package com.geomaster.core.score;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Wilson 95 % intervals (geo-score REQ-2) against reference values (z = 1.96). */
class WilsonTest {

    @ParameterizedTest
    @CsvSource({
            // successes, n, value, low, high (percent)
            "0, 10, 0.0, 0.0, 27.75",
            "5, 10, 50.0, 23.66, 76.34",
            "10, 10, 100.0, 72.25, 100.0",
            "20, 100, 20.0, 13.34, 28.88",
            "1, 1, 100.0, 20.65, 100.0",
    })
    void matchesReferenceValues(int successes, int n, double value, double low, double high) {
        Estimate e = Wilson.estimate(successes, n);
        assertEquals(value, e.value(), 0.01);
        assertEquals(low, e.low(), 0.01);
        assertEquals(high, e.high(), 0.01);
        assertEquals(n, e.n());
    }

    @Test
    void emptyDenominatorHasNoValue() {
        Estimate e = Wilson.estimate(0, 0);
        assertNull(e.value());
        assertNull(e.low());
        assertFalse(e.sufficient());
    }

    @Test
    void sufficiencyStartsAtThirty() {
        assertFalse(Wilson.estimate(5, 29).sufficient());
        assertTrue(Wilson.estimate(5, 30).sufficient());
    }

    @Test
    void rejectsImpossibleCounts() {
        assertThrows(IllegalArgumentException.class, () -> Wilson.estimate(3, 2));
        assertThrows(IllegalArgumentException.class, () -> Wilson.estimate(-1, 2));
    }

    @Test
    void coversTheTrueProportionAboutNinetyFivePercentOfTheTime() {
        SplittableRandom random = new SplittableRandom(42);
        int runs = 2_000;
        int covered = 0;
        for (int run = 0; run < runs; run++) {
            int hits = 0;
            for (int i = 0; i < 100; i++) {
                if (random.nextDouble() < 0.2) {
                    hits++;
                }
            }
            Estimate e = Wilson.estimate(hits, 100);
            if (e.low() <= 20 && 20 <= e.high()) {
                covered++;
            }
        }
        double coverage = (double) covered / runs;
        assertTrue(coverage >= 0.93 && coverage <= 0.98, "coverage " + coverage);
    }
}
