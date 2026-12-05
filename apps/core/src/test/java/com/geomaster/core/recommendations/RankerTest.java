package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.geomaster.core.recommendations.RecommendationType.Level;
import com.geomaster.core.score.Axis;
import com.geomaster.core.score.Weights;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Point range arithmetic and ranking (recommendations REQ-3, REQ-4). */
class RankerTest {

    static final Weights GEO1 = new Weights("geo-1", 0.35, 0.20, 0.20, 0.15, 0.10);

    static Candidate candidate(String topic, int affected, int reach, int window, Set<String> engines,
                               Axis secondary, double gain) {
        List<UUID> units = IntStream.range(0, affected).mapToObj(i -> UUID.randomUUID()).toList();
        return new Candidate(RecommendationType.CREATE_FAQ, Map.of("topic", topic), "en", units,
                Set.of(UUID.randomUUID()), engines, secondary, gain, reach, window, units.subList(0, 1));
    }

    @Test
    void presenceRangeAssumesAQuarterToThreeQuartersOfTheReach() {
        // 10 of 40 answers reachable: presence +25 points at most; P weight 0.35 → 8.75.
        PointRange.Range r = PointRange.of(candidate("how_to", 10, 10, 40, Set.of("openai"), null, 0), GEO1, true);
        assertEquals(2.0, r.low());
        assertEquals(6.5, r.high());
    }

    @Test
    void withoutTechnicalTheWeightsRescale() {
        // 0.35 / 0.9 × 25 = 9.72 → 2.43 → 2.5, 7.29 → 7.5.
        PointRange.Range r = PointRange.of(candidate("how_to", 10, 10, 40, Set.of("openai"), null, 0), GEO1, false);
        assertEquals(2.5, r.low());
        assertEquals(7.5, r.high());
    }

    @Test
    void secondaryAxisAddsItsWeightedGain() {
        // Prominence only: 0.20 × 40 = 8 → 2.0 … 6.0.
        PointRange.Range r = PointRange.of(candidate("pricing", 5, 0, 40, Set.of("openai"), Axis.PROMINENCE, 40),
                GEO1, true);
        assertEquals(2.0, r.low());
        assertEquals(6.0, r.high());
    }

    @Test
    void aRangeBelowHalfAPointIsDropped() {
        assertNull(PointRange.of(candidate("how_to", 5, 0, 40, Set.of("openai"), null, 0), GEO1, true));
        // 1 of 200: 0.35 × 0.5 × 0.75 = 0.13 → 0.0.
        assertNull(PointRange.of(candidate("how_to", 1, 1, 200, Set.of("openai"), null, 0), GEO1, true));
    }

    @Test
    void confidenceFollowsAffectedAnswersAndEngines() {
        assertEquals(Level.HIGH, Ranker.confidence(candidate("a", 30, 0, 60, Set.of("openai", "gemini"), null, 0)));
        assertEquals(Level.MEDIUM, Ranker.confidence(candidate("a", 30, 0, 60, Set.of("openai"), null, 0)));
        assertEquals(Level.MEDIUM, Ranker.confidence(candidate("a", 10, 0, 60, Set.of("openai"), null, 0)));
        assertEquals(Level.LOW, Ranker.confidence(candidate("a", 9, 0, 60, Set.of("openai"), null, 0)));
    }

    @Test
    void impactFollowsTheMidpoint() {
        assertEquals(Level.HIGH, Ranker.impact(new PointRange.Range(2, 4)));
        assertEquals(Level.MEDIUM, Ranker.impact(new PointRange.Range(0.5, 1.5)));
        assertEquals(Level.LOW, Ranker.impact(new PointRange.Range(0, 1.5)));
    }

    @Test
    void ranksByMidpointTimesConfidenceAndLabelsByThirds() {
        List<Candidate> cs = new ArrayList<>();
        cs.add(candidate("small", 9, 4, 40, Set.of("openai"), null, 0));              // 3.5 mid × 0.5
        cs.add(candidate("big", 30, 20, 60, Set.of("openai", "gemini"), null, 0));   // 5.75 mid × 1.0
        cs.add(candidate("mid", 12, 12, 60, Set.of("openai"), null, 0));             // 3.5 mid × 0.75
        cs.add(candidate("none", 5, 0, 40, Set.of("openai"), null, 0));              // dropped
        List<Ranker.Ranked> ranked = new Ranker(GEO1, 12).rank(cs, true);
        assertEquals(List.of("big", "mid", "small"),
                ranked.stream().map(r -> r.candidate().target().get("topic")).toList());
        assertEquals(List.of("p1", "p2", "p3"), ranked.stream().map(Ranker.Ranked::label).toList());
        assertEquals(Level.MEDIUM, ranked.get(0).effort());
        assertEquals(List.of("big"),
                new Ranker(GEO1, 1).rank(cs, true).stream().map(r -> r.candidate().target().get("topic")).toList());
    }

    @Test
    void labelsSplitIntoThirdsRoundedUp() {
        assertEquals(List.of("p1", "p1", "p2", "p2", "p3"),
                IntStream.range(0, 5).mapToObj(i -> Ranker.label(i, 5)).toList());
        assertEquals(List.of("p1"), List.of(Ranker.label(0, 1)));
    }
}
