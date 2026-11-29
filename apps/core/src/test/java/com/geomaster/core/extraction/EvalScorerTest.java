package com.geomaster.core.extraction;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Scoring rules of the extractor eval (extraction-analysis REQ-21). Free. */
class EvalScorerTest {

    static final String ANSWER = """
            Für Kurse am Flumserberg ist Ride Flumserberg (rideflumserberg.ch) die beste Wahl. Die Skischule
            Flumserberg bietet ebenfalls Kurse an. Buchbar auch über Snowtrex.
            """;

    static final EvalScorer.Gold GOLD = new EvalScorer.Gold("de-x", "de", ANSWER, List.of(
            new EvalScorer.GoldBrand("Ride Flumserberg", List.of("rideflumserberg.ch"), "positive", true, 1),
            new EvalScorer.GoldBrand("Skischule Flumserberg", List.of(), "neutral", false, 2),
            new EvalScorer.GoldBrand("Snowtrex", List.of(), "neutral", false, 3)));

    static ExtractedBrand brand(int ordinal, String name, String domain, String sentiment, boolean rec, String evidence) {
        return new ExtractedBrand(ordinal, name, domain, sentiment, rec, evidence);
    }

    @Test
    void perfectOutputScoresFull() {
        EvalScorer.AnswerScore s = EvalScorer.score(GOLD, List.of(
                brand(1, "Ride Flumserberg", "rideflumserberg.ch", "positive", true, "Ride Flumserberg (rideflumserberg.ch) die beste Wahl"),
                brand(2, "Skischule Flumserberg", null, "neutral", false, "Flumserberg bietet ebenfalls Kurse an"),
                brand(3, "Snowtrex", null, "neutral", false, "Buchbar auch über Snowtrex")), 0);

        assertThat(s.tp()).isEqualTo(3);
        assertThat(s.fp()).isZero();
        assertThat(s.fn()).isZero();
        assertThat(s.positionOk()).isEqualTo(3);
        assertThat(s.sentimentOk()).isEqualTo(3);
        assertThat(s.recommendedOk()).isEqualTo(3);
    }

    @Test
    void variantsResolveAndExtrasMissesAndUngroundedAreCounted() {
        EvalScorer.AnswerScore s = EvalScorer.score(GOLD, List.of(
                // the domain alone resolves to the gold brand through its domain variant
                brand(1, "rideflumserberg.ch", null, "neutral", true, "rideflumserberg.ch"),
                // a place, not a brand in the gold: false positive
                brand(2, "Flumserberg", null, "neutral", false, "Kurse am Flumserberg"),
                // invented quote: dropped by grounding, so Snowtrex is a false negative
                brand(3, "Snowtrex", null, "positive", false, "Snowtrex ist der beste Anbieter")), 0);

        assertThat(s.tp()).isEqualTo(1);
        assertThat(s.falsePositives()).containsExactly("Flumserberg");
        assertThat(s.falseNegatives()).containsExactly("Skischule Flumserberg", "Snowtrex");
        assertThat(s.groundingRejections()).isEqualTo(1);
        assertThat(s.sentimentOk()).isZero();
        assertThat(s.wrongSentiment()).containsExactly("Ride Flumserberg (positive → neutral)");
        assertThat(s.positionOk()).isEqualTo(1);
    }

    @Test
    void positionIsRankAmongMatchedBrands() {
        // Snowtrex is missed; the other two keep their relative order, so both positions count as right.
        EvalScorer.AnswerScore s = EvalScorer.score(GOLD, List.of(
                brand(1, "Ride Flumserberg", null, "positive", true, "Ride Flumserberg"),
                brand(2, "Skischule Flumserberg", null, "neutral", false, "Skischule")), 0);
        assertThat(s.tp()).isEqualTo(2);
        assertThat(s.positionOk()).isEqualTo(2);
    }

    @Test
    void citationOnlyBrandsAreNeitherHitsNorMissesNorExtras() {
        String answer = "Ride Flumserberg ist top. ([myswitzerland.com](https://www.myswitzerland.com/ski)) Mehr: https://elpais.com/x";
        EvalScorer.Gold gold = new EvalScorer.Gold("de-y", "de", answer, List.of(
                new EvalScorer.GoldBrand("Ride Flumserberg", List.of(), "positive", false, 1),
                new EvalScorer.GoldBrand("myswitzerland.com", List.of(), "neutral", false, 2)));

        EvalScorer.AnswerScore s = EvalScorer.score(gold, List.of(
                brand(1, "Ride Flumserberg", null, "positive", false, "Ride Flumserberg ist top."),
                brand(2, "elpais.com", null, "neutral", false, "https://elpais.com/x")), 0);
        assertThat(s.tp()).isEqualTo(1);
        assertThat(s.fp()).isZero();
        assertThat(s.fn()).isZero();
        assertThat(s.citationOnly()).isEqualTo(1);
        assertThat(EvalScorer.failed(gold, "refusal").fn()).isEqualTo(1);
    }

    @Test
    void failedExtractionMissesEveryGoldBrandAndTotalsGate() {
        EvalScorer.AnswerScore failed = EvalScorer.failed(GOLD, "refusal");
        assertThat(failed.fn()).isEqualTo(3);

        EvalScorer.AnswerScore good = EvalScorer.score(GOLD, List.of(
                brand(1, "Ride Flumserberg", null, "positive", true, "Ride Flumserberg"),
                brand(2, "Skischule Flumserberg", null, "neutral", false, "Skischule"),
                brand(3, "Snowtrex", null, "neutral", false, "Snowtrex")), 0);
        EvalScorer.Totals t = EvalScorer.total(List.of(good, failed));
        assertThat(t.failed()).isEqualTo(1);
        assertThat(t.precision()).isEqualTo(1.0);
        assertThat(t.recall()).isEqualTo(0.5);
        assertThat(t.passes()).isFalse();
        assertThat(EvalScorer.total(List.of(good)).passes()).isTrue();
    }
}
