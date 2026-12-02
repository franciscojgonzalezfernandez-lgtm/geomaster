package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Pins formula version → weights (NFR-13). If this fails, a weight in application.properties changed:
 * bump {@code geomaster.score.formula-version} and ADD a line here. Never edit an existing line: stored
 * snapshots refer to it.
 */
class WeightsTest {

    static final Map<String, String> PINS = Map.of(
            "geo-1", "P=0.3500 R=0.2000 V=0.2000 A=0.1500 T=0.1000");

    @Test
    void configuredVersionMatchesItsPinnedWeights() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            p.load(in);
        }
        Weights w = new Weights(p.getProperty("geomaster.score.formula-version"),
                Double.parseDouble(p.getProperty("geomaster.score.weights.presence")),
                Double.parseDouble(p.getProperty("geomaster.score.weights.prominence")),
                Double.parseDouble(p.getProperty("geomaster.score.weights.share-of-voice")),
                Double.parseDouble(p.getProperty("geomaster.score.weights.authority")),
                Double.parseDouble(p.getProperty("geomaster.score.weights.technical")));
        String pinned = PINS.get(w.formulaVersion());
        assertNotNull(pinned, "no pin for " + w.formulaVersion() + "; add: \"" + w.formulaVersion() + "\", \"" + w.canonical() + "\"");
        assertEquals(pinned, w.canonical(), "weights changed: bump geomaster.score.formula-version and add a pin");
    }

    @Test
    void defaultsMatchThePrd() {
        assertEquals(PINS.get("geo-1"), new ScoreProperties(null, null, null).toWeights().canonical());
    }

    @Test
    void withoutTechnicalTheOtherWeightsAreRescaled() {
        Weights w = new ScoreProperties(null, null, null).toWeights();
        assertEquals(0.35 / 0.9, w.effective(Axis.PRESENCE, false), 1e-12);
        assertEquals(0, w.effective(Axis.TECHNICAL, false));
        double sum = 0;
        for (Axis a : Axis.values()) {
            sum += w.effective(a, false);
        }
        assertEquals(1, sum, 1e-12);
        assertEquals("geo-1-noT", w.versionFor(false));
        assertEquals("geo-1", w.versionFor(true));
    }

    @Test
    void rejectsWeightsThatDoNotSumToOne() {
        assertThrows(IllegalArgumentException.class, () -> new Weights("geo-1", 0.4, 0.2, 0.2, 0.15, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new Weights("v1", 0.35, 0.2, 0.2, 0.15, 0.1));
    }
}
