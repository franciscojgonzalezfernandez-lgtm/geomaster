package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.geomaster.core.recommendations.RecommendationType.Level;
import com.geomaster.core.score.Axis;
import com.geomaster.core.score.Weights;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Technical candidates from web audit checks (web-audit T4, REQ-9). */
class TechnicalCandidatesTest {

    static final Weights GEO1 = new Weights("geo-1", 0.35, 0.20, 0.20, 0.15, 0.10);

    private final CandidateDetector detector = new CandidateDetector(Thresholds.defaults());

    static final String CHECKS = """
            [{"id":"ai_bots","weight":25,"outcome":"fail","fraction":0.0,"evidence":{}},
             {"id":"llms_txt","weight":10,"outcome":"pass","fraction":1.0,"evidence":{}},
             {"id":"structured_data","weight":20,"outcome":"partial","fraction":0.5,"evidence":{}},
             {"id":"sitemap","weight":15,"outcome":"pass","fraction":1.0,"evidence":{}},
             {"id":"content_without_js","weight":20,"outcome":"pass","fraction":1.0,"evidence":{}},
             {"id":"hreflang","weight":10,"outcome":"not_applicable","fraction":0.0,"evidence":{}}]
            """;

    @Test
    void gainIsTheCheckShareOfApplicableWeightsTimesWhatIsMissing() {
        List<CandidateInput.TechnicalCheck> checks = RecommendationFactsRepository.technicalChecks(CHECKS);
        assertEquals(2, checks.size());
        assertEquals("ai_bots", checks.get(0).id());
        assertEquals(100.0 * 25 / 90, checks.get(0).gain(), 1e-9);
        assertEquals("structured_data", checks.get(1).id());
        assertEquals(100.0 * 20 / 90 * 0.5, checks.get(1).gain(), 1e-9);
    }

    static CandidateInput input(List<CandidateInput.TechnicalCheck> technical) {
        List<CandidateInput.Answer> answers = new ArrayList<>(CandidateDetectorTest.filler(20));
        CandidateDetectorTest.A de = new CandidateDetectorTest.A();
        de.locale = "de";
        de.own = 1;
        de.sentiment = "neutral";
        de.cited = List.of(new CandidateInput.Cited(CandidateDetectorTest.OWN, "own"));
        answers.addAll(CandidateDetectorTest.times(25, de));
        return new CandidateInput(answers, CandidateDetectorTest.OWN, true, technical);
    }

    @Test
    void oneSiteWideCandidatePerCheckInTheMainLanguage() {
        List<Candidate> out = detector.detect(input(RecommendationFactsRepository.technicalChecks(CHECKS)));
        List<Candidate> technical = out.stream().filter(c -> c.type() == RecommendationType.TECHNICAL).toList();
        assertEquals(2, technical.size());
        Candidate c = technical.get(0);
        assertEquals("technical:de:check=ai_bots", c.key()); // 25 German answers outnumber 20 English ones
        assertTrue(c.affected().isEmpty());
        assertEquals(Axis.TECHNICAL, c.secondary());
        assertEquals(0, c.presenceReach());
    }

    @Test
    void technicalCandidatesAreRankedWithHighConfidenceOnlyWhenTheScoreHasT() {
        List<Candidate> technical = detector.detect(input(RecommendationFactsRepository.technicalChecks(CHECKS)));
        Ranker ranker = new Ranker(GEO1, 25);
        List<Ranker.Ranked> ranked = ranker.rank(technical, true);
        Ranker.Ranked bots = ranked.stream().filter(r -> r.key().endsWith("ai_bots")).findFirst().orElseThrow();
        assertEquals(Level.HIGH, bots.confidence());
        // 0.10 × 27.8 = 2.78 points reachable → 0.5 to 2.0.
        assertEquals(0.5, bots.range().low());
        assertEquals(2.0, bots.range().high());
        assertTrue(ranker.rank(technical, false).stream().noneMatch(r -> r.candidate().type() == RecommendationType.TECHNICAL));
    }

    @Test
    void noAuditMeansNoTechnicalCandidates() {
        List<Candidate> out = detector.detect(input(List.of()));
        assertTrue(out.stream().noneMatch(c -> c.type() == RecommendationType.TECHNICAL));
    }
}
