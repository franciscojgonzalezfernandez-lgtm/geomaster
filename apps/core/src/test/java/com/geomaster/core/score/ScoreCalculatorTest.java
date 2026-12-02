package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** GEO Score axes, composite, intervals and sufficiency (geo-score REQ-2..REQ-7). */
class ScoreCalculatorTest {

    static final UUID OWN = UUID.randomUUID();
    static final UUID C1 = UUID.randomUUID();
    static final UUID C2 = UUID.randomUUID();
    static final Weights GEO_1 = new ScoreProperties(null, null, null).toWeights();
    static final ScoreCalculator CALC = new ScoreCalculator(GEO_1, 2_000);

    static AnswerFact fact(UUID prompt, String engine, Integer ownPosition, Set<UUID> competitors,
                           boolean cited, boolean ownCited) {
        return new AnswerFact(UUID.randomUUID(), UUID.randomUUID(), prompt, "de", "reviews", engine, "m-1",
                ownPosition, competitors, 0, cited, ownCited);
    }

    /** 4 answers: P = 2/4, R = (1 + 0.6)/2, V = 2/(2+4), A = 1/3. */
    static List<AnswerFact> fixture() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        return List.of(
                fact(p1, "openai", 1, Set.of(C1), true, true),
                fact(p1, "gemini", 3, Set.of(C1, C2), true, false),
                fact(p2, "openai", null, Set.of(C2), false, false),
                fact(p2, "claude", null, Set.of(), true, false));
    }

    @Test
    void axesAndCompositeMatchTheFormula() {
        ScoreResult r = CALC.calculate(fixture(), OWN, List.of(C1, C2), 50.0, 1L);
        assertEquals("geo-1", r.formulaVersion());
        assertEquals(50.0, r.axis(Axis.PRESENCE).estimate().value(), 1e-9);
        assertEquals(80.0, r.axis(Axis.PROMINENCE).estimate().value(), 1e-9);
        assertEquals(100.0 / 3, r.axis(Axis.SHARE_OF_VOICE).estimate().value(), 1e-9);
        assertEquals(100.0 / 3, r.axis(Axis.AUTHORITY).estimate().value(), 1e-9);
        assertEquals(50.0, r.axis(Axis.TECHNICAL).estimate().value(), 1e-9);
        // 100 × (0.35·0.5 + 0.2·0.8 + 0.2·⅓ + 0.15·⅓) + 0.1·50
        assertEquals(100 * (0.175 + 0.16 + 0.35 / 3) + 5, r.score().value(), 1e-9);
        assertEquals(4, r.answers());
        assertFalse(r.score().sufficient());
    }

    @Test
    void withoutTechnicalTheCompositeIsRescaledAndTIsPending() {
        ScoreResult r = CALC.calculate(fixture(), OWN, List.of(C1, C2), null, 1L);
        assertEquals("geo-1-noT", r.formulaVersion());
        assertEquals(100 * (0.175 + 0.16 + 0.35 / 3) / 0.9, r.score().value(), 1e-9);
        assertEquals(ScoreResult.Status.PENDING, r.axis(Axis.TECHNICAL).status());
        assertNull(r.axis(Axis.TECHNICAL).estimate().value());
        assertEquals(0.35 / 0.9, r.axis(Axis.PRESENCE).weight(), 1e-12);
    }

    @Test
    void zeroDenominatorAxesCountAsZeroAndAreInsufficient() {
        List<AnswerFact> facts = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            facts.add(fact(UUID.randomUUID(), "openai", null, Set.of(), false, false));
        }
        ScoreResult r = CALC.calculate(facts, OWN, List.of(), null, 1L);
        assertEquals(0.0, r.score().value(), 1e-9);
        assertTrue(r.score().sufficient());
        assertEquals(ScoreResult.Status.OK, r.axis(Axis.PRESENCE).status());
        assertEquals(ScoreResult.Status.INSUFFICIENT, r.axis(Axis.PROMINENCE).status());
        assertNull(r.axis(Axis.PROMINENCE).estimate().value());
        assertEquals(ScoreResult.Status.INSUFFICIENT, r.axis(Axis.SHARE_OF_VOICE).status());
        assertEquals(ScoreResult.Status.INSUFFICIENT, r.axis(Axis.AUTHORITY).status());
    }

    @Test
    void noAnswersGivesAnEmptyScore() {
        ScoreResult r = CALC.calculate(List.of(), OWN, List.of(C1), null, 1L);
        assertNull(r.score().value());
        assertEquals(0, r.answers());
        assertEquals(0, r.engines().size());
        assertEquals(2, r.brands().size());
    }

    @Test
    void sufficiencyBoundaryIsThirtyAnswers() {
        assertFalse(CALC.calculate(answers(29), OWN, List.of(), null, 1L).score().sufficient());
        assertTrue(CALC.calculate(answers(30), OWN, List.of(), null, 1L).score().sufficient());
    }

    @Test
    void enginesAndBrandsAreCounted() {
        ScoreResult r = CALC.calculate(fixture(), OWN, List.of(C1, C2), null, 1L);
        assertEquals(List.of("claude", "gemini", "openai"), r.engines().stream().map(ScoreResult.EngineResult::engine).toList());
        ScoreResult.EngineResult openai = r.engines().get(2);
        assertEquals(2, openai.answers());
        assertEquals(1, openai.hits());
        assertEquals(OWN, r.brands().get(0).brandId());
        assertTrue(r.brands().get(0).own());
        assertEquals(List.of(2, 2, 2), r.brands().stream().map(ScoreResult.BrandShare::mentions).toList());
        assertEquals(100.0 / 3, r.brands().get(1).share().value(), 1e-9);
    }

    @Test
    void intervalsContainTheEstimateAndStayInRange() {
        ScoreResult r = CALC.calculate(answers(120), OWN, List.of(), null, 7L);
        Estimate s = r.score();
        assertTrue(s.low() <= s.value() && s.value() <= s.high());
        assertTrue(s.low() >= 0 && s.high() <= 100);
        Estimate prom = r.axis(Axis.PROMINENCE).estimate();
        assertTrue(prom.low() <= prom.value() && prom.value() <= prom.high());
    }

    @Test
    void sameSeedSameInterval() {
        List<AnswerFact> facts = answers(120);
        ScoreResult a = CALC.calculate(facts, OWN, List.of(), null, ScoreSeed.of("p", "s", "geo-1", ""));
        ScoreResult b = CALC.calculate(facts, OWN, List.of(), null, ScoreSeed.of("p", "s", "geo-1", ""));
        ScoreResult c = CALC.calculate(facts, OWN, List.of(), null, ScoreSeed.of("p", "s", "geo-1", "engine=openai"));
        assertEquals(a, b);
        assertNotEquals(a.score().low(), c.score().low());
    }

    @Test
    void clusterBootstrapCoversAPresenceOnlyScore() {
        // Weights with P only, one answer per prompt: the composite is presence, p = 0.2.
        ScoreCalculator presenceOnly = new ScoreCalculator(new Weights("geo-99", 1, 0, 0, 0, 0), 1_000);
        SplittableRandom random = new SplittableRandom(3);
        int runs = 300;
        int covered = 0;
        for (int run = 0; run < runs; run++) {
            List<AnswerFact> facts = new ArrayList<>();
            for (int i = 0; i < 300; i++) {
                facts.add(fact(UUID.randomUUID(), "openai", random.nextDouble() < 0.2 ? 1 : null, Set.of(), false, false));
            }
            Estimate e = presenceOnly.calculate(facts, OWN, List.of(), 0.0, run).score();
            if (e.low() <= 20 && 20 <= e.high()) {
                covered++;
            }
        }
        double coverage = (double) covered / runs;
        assertTrue(coverage >= 0.91 && coverage <= 0.99, "coverage " + coverage);
    }

    @Test
    void clustersWidenTheIntervalWhenAnswersToAPromptAgree() {
        // Same 60 answers, once as 60 independent prompts, once as 6 prompts that always agree.
        List<AnswerFact> independent = new ArrayList<>();
        List<AnswerFact> clustered = new ArrayList<>();
        UUID[] prompts = new UUID[6];
        for (int i = 0; i < 6; i++) {
            prompts[i] = UUID.randomUUID();
        }
        for (int i = 0; i < 60; i++) {
            Integer pos = (i / 10) % 2 == 0 ? 1 : null;
            independent.add(fact(UUID.randomUUID(), "openai", pos, Set.of(), false, false));
            clustered.add(fact(prompts[i / 10], "openai", pos, Set.of(), false, false));
        }
        Estimate wide = CALC.calculate(clustered, OWN, List.of(), null, 5L).score();
        Estimate narrow = CALC.calculate(independent, OWN, List.of(), null, 5L).score();
        assertEquals(wide.value(), narrow.value(), 1e-9);
        assertTrue(wide.high() - wide.low() > narrow.high() - narrow.low());
    }

    /** {@code n} answers, each its own prompt, half naming the own brand at positions 1..3. */
    static List<AnswerFact> answers(int n) {
        List<AnswerFact> facts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Integer pos = i % 2 == 0 ? 1 + (i % 3) : null;
            facts.add(fact(UUID.randomUUID(), i % 3 == 0 ? "openai" : "claude", pos,
                    i % 4 == 0 ? Set.of(C1) : Set.of(), i % 5 != 0, pos != null && i % 5 != 0 && i % 7 == 0));
        }
        return facts;
    }
}
