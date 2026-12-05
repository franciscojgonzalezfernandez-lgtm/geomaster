package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Verification decisions (recommendations REQ-14): clear gain, no change, pooling, insufficient. */
class VerifierTest {

    @Test
    void aClearGainIsVerified() {
        Verifier.Decision d = Verifier.decide(2, 20, 12, 20, 1);
        assertEquals(Verifier.Outcome.VERIFIED, d.outcome());
        assertEquals(50.0, d.diff(), 1e-9);
        assertTrue(d.diffLow() > 0 && d.diffHigh() > d.diff());
        assertEquals(10.0, d.before().value(), 1e-9);
        assertEquals(60.0, d.after().value(), 1e-9);
    }

    @Test
    void noChangeOrASmallGainIsNoImpact() {
        assertEquals(Verifier.Outcome.NO_IMPACT, Verifier.decide(4, 20, 4, 20, 1).outcome());
        Verifier.Decision small = Verifier.decide(4, 20, 7, 20, 1);
        assertEquals(Verifier.Outcome.NO_IMPACT, small.outcome());
        assertTrue(small.diffLow() < 0 && small.diffHigh() > 0);
        assertEquals(Verifier.Outcome.NO_IMPACT, Verifier.decide(10, 20, 2, 20, 1).outcome());
    }

    @Test
    void fewerThanTenAnswersWaitsUpToThreeScans() {
        Verifier.Decision wait = Verifier.decide(0, 20, 6, 6, 1);
        assertEquals(Verifier.Outcome.WAIT, wait.outcome());
        assertNull(wait.diff());
        assertEquals(Verifier.Outcome.WAIT, Verifier.decide(0, 20, 6, 9, 2).outcome());
        // Third scan: decide with what was pooled.
        assertEquals(Verifier.Outcome.VERIFIED, Verifier.decide(0, 20, 8, 9, 3).outcome());
        // Ten answers on the first scan: decide at once.
        assertEquals(Verifier.Outcome.VERIFIED, Verifier.decide(0, 20, 8, 10, 1).outcome());
    }

    @Test
    void withoutAnswersAfterThreeScansItIsNoImpact() {
        Verifier.Decision d = Verifier.decide(3, 20, 0, 0, 3);
        assertEquals(Verifier.Outcome.NO_IMPACT, d.outcome());
        assertNull(d.diff());
    }
}
