package com.geomaster.core.recommendations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.geomaster.core.recommendations.CandidateInput.Answer;
import com.geomaster.core.recommendations.CandidateInput.Cited;
import com.geomaster.core.score.Axis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Each candidate rule at and around its threshold (recommendations REQ-1, REQ-2, REQ-5). */
class CandidateDetectorTest {

    static final UUID RIVAL = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final String OWN = "rideflumserberg.ch";

    private final CandidateDetector detector = new CandidateDetector(Thresholds.defaults());

    /** Builder for one answer; defaults name nothing and cite nothing. */
    static final class A {
        String topic = "use_cases";
        String locale = "en";
        String engine = "openai";
        Integer own;
        String sentiment;
        Map<UUID, Integer> rivals = Map.of();
        List<String> untracked = List.of();
        List<Cited> cited = List.of();

        static A of(String topic) {
            A a = new A();
            a.topic = topic;
            return a;
        }

        A own(int position, String sentiment) {
            this.own = position;
            this.sentiment = sentiment;
            return this;
        }

        A rival(int position) {
            this.rivals = Map.of(RIVAL, position);
            return this;
        }

        A engine(String engine) {
            this.engine = engine;
            return this;
        }

        A cites(String domain, String cls) {
            this.cited = List.of(new Cited(domain, cls));
            return this;
        }

        A untracked(String... names) {
            this.untracked = List.of(names);
            return this;
        }

        Answer build() {
            return new Answer(UUID.randomUUID(), UUID.nameUUIDFromBytes((topic + engine).getBytes()), topic, locale,
                    engine, own, sentiment, rivals, Map.of(RIVAL, "Rival School"), untracked, cited);
        }
    }

    /** Answers that trigger no rule: own brand first, own domain cited. */
    static List<Answer> filler(int n) {
        List<Answer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(A.of("use_cases").own(1, "neutral").cites(OWN, "own").build());
        }
        return out;
    }

    static List<Answer> times(int n, A a) {
        List<Answer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(a.build());
        }
        return out;
    }

    @SafeVarargs
    static CandidateInput input(List<Answer>... parts) {
        List<Answer> all = new ArrayList<>();
        for (List<Answer> p : parts) {
            all.addAll(p);
        }
        return new CandidateInput(all, OWN);
    }

    List<Candidate> of(CandidateInput in, RecommendationType type) {
        return detector.detect(in).stream().filter(c -> c.type() == type).toList();
    }

    @Test
    void fillerAloneYieldsNothing() {
        assertEquals(List.of(), detector.detect(input(filler(40))));
    }

    @Test
    void windowBelowThirtyAnswersYieldsNothing() {
        CandidateInput in = input(filler(19), times(10, A.of("how_to")));
        assertFalse(detector.sufficient(in));
        assertEquals(List.of(), detector.detect(in));
        assertTrue(detector.sufficient(input(filler(20), times(10, A.of("how_to")))));
    }

    @Test
    void enterCitedSourcesNeedsThreeLostAnswersCitingTheDomain() {
        A lost = A.of("use_cases").rival(1).cites("guide.ch", "third_party");
        List<Candidate> hit = of(input(filler(30), times(3, lost)), RecommendationType.ENTER_CITED_SOURCES);
        assertEquals(1, hit.size());
        Candidate c = hit.get(0);
        assertEquals(Map.of("domain", "guide.ch"), c.target());
        assertEquals(3, c.affected().size());
        assertEquals(3, c.presenceReach());
        assertEquals(Axis.AUTHORITY, c.secondary());
        assertEquals(List.of(), of(input(filler(30), times(2, lost)), RecommendationType.ENTER_CITED_SOURCES));
        A notLost = A.of("use_cases").own(2, "neutral").rival(1).cites("guide.ch", "third_party");
        assertEquals(List.of(), of(input(filler(30), times(5, notLost)), RecommendationType.ENTER_CITED_SOURCES));
    }

    @Test
    void closeCompetitorGapWhenARivalLeadsThirtyPercentOfAbsentAnswers() {
        List<Candidate> hit = of(input(filler(30), times(5, A.of("pricing").rival(1)),
                times(5, A.of("pricing"))), RecommendationType.CLOSE_COMPETITOR_GAP);
        assertEquals(1, hit.size());
        assertEquals("Rival School", hit.get(0).target().get("competitor"));
        assertEquals("pricing", hit.get(0).target().get("topic"));
        assertEquals(Axis.SHARE_OF_VOICE, hit.get(0).secondary());
        // 5 of 20 absent answers = 25 %: below the share.
        assertEquals(List.of(), of(input(filler(30), times(5, A.of("pricing").rival(1)),
                times(15, A.of("pricing"))), RecommendationType.CLOSE_COMPETITOR_GAP));
    }

    @Test
    void createFaqWhenHowToPresenceIsBelowAQuarter() {
        A named = A.of("how_to").own(1, "neutral").cites(OWN, "own");
        List<Candidate> hit = of(input(filler(30), times(2, named), times(8, A.of("how_to"))),
                RecommendationType.CREATE_FAQ);
        assertEquals(1, hit.size());
        assertEquals(10, hit.get(0).affected().size());
        assertEquals(8, hit.get(0).presenceReach());
        assertEquals(List.of(), of(input(filler(30), times(3, named), times(7, A.of("how_to"))),
                RecommendationType.CREATE_FAQ));
    }

    @Test
    void comparisonContentForAlternativesWithLowPresence() {
        List<Candidate> hit = of(input(filler(30), times(6, A.of("alternatives"))),
                RecommendationType.COMPARISON_CONTENT);
        assertEquals(Map.of("topic", "alternatives"), hit.get(0).target());
        // Fewer answers than a group needs: no rule reads it.
        assertEquals(List.of(), of(input(filler(30), times(4, A.of("alternatives"))),
                RecommendationType.COMPARISON_CONTENT));
    }

    @Test
    void amplifyPositiveWhenMentionsArePositiveButPresenceIsLow() {
        A positive = A.of("reviews").own(1, "positive").cites(OWN, "own");
        assertEquals(1, of(input(filler(30), times(4, positive), times(6, A.of("reviews"))),
                RecommendationType.AMPLIFY_POSITIVE).size());
        assertEquals(List.of(), of(input(filler(30), times(6, positive), times(4, A.of("reviews"))),
                RecommendationType.AMPLIFY_POSITIVE));
        A neutral = A.of("reviews").own(1, "neutral").cites(OWN, "own");
        assertEquals(List.of(), of(input(filler(30), times(2, positive), times(2, neutral),
                times(6, A.of("reviews"))), RecommendationType.AMPLIFY_POSITIVE));
    }

    @Test
    void increaseProminenceWhenThePresentBrandComesLate() {
        A late = A.of("pricing").own(3, "neutral").cites(OWN, "own");
        List<Candidate> hit = of(input(filler(30), times(5, late), times(5, A.of("pricing"))),
                RecommendationType.INCREASE_PROMINENCE);
        assertEquals(1, hit.size());
        assertEquals(5, hit.get(0).affected().size());
        assertEquals(0, hit.get(0).presenceReach());
        assertEquals(Axis.PROMINENCE, hit.get(0).secondary());
        A second = A.of("pricing").own(2, "neutral").cites(OWN, "own");
        assertEquals(List.of(), of(input(filler(30), times(5, second), times(5, A.of("pricing"))),
                RecommendationType.INCREASE_PROMINENCE));
    }

    @Test
    void increaseVisibilityForAnEngineTwentyPointsBehind() {
        A named = A.of("use_cases").own(1, "neutral").cites(OWN, "own");
        List<Candidate> hit = of(input(filler(20), times(2, named.engine("gemini")),
                times(8, A.of("use_cases").engine("gemini"))), RecommendationType.INCREASE_VISIBILITY);
        assertEquals(1, hit.size());
        assertEquals(Map.of("engine", "gemini"), hit.get(0).target());
        assertEquals(8, hit.get(0).presenceReach());
        A gemNamed = A.of("use_cases").own(1, "neutral").cites(OWN, "own").engine("gemini");
        assertEquals(List.of(), of(input(filler(20), times(9, gemNamed), times(1, A.of("use_cases").engine("gemini"))),
                RecommendationType.INCREASE_VISIBILITY));
    }

    @Test
    void quoteBlockWhenTheOwnDomainIsRarelyCited() {
        A namedOther = A.of("use_cases").own(1, "neutral").cites("guide.ch", "third_party");
        List<Answer> cited = times(2, A.of("use_cases").own(1, "neutral").cites(OWN, "own"));
        List<Candidate> hit = of(input(cited, times(28, namedOther)), RecommendationType.QUOTE_BLOCK);
        assertEquals(1, hit.size());
        assertEquals(Map.of("domain", OWN), hit.get(0).target());
        assertEquals(28, hit.get(0).affected().size());
        assertEquals(0, hit.get(0).presenceReach());
        // 3 of 30 = 10 %: not below the share.
        List<Answer> three = times(3, A.of("use_cases").own(1, "neutral").cites(OWN, "own"));
        assertEquals(List.of(), of(input(three, times(27, namedOther)), RecommendationType.QUOTE_BLOCK));
    }

    @Test
    void trackEmergingCompetitorNamedInFifteenPercent() {
        A newco = A.of("use_cases").own(1, "neutral").cites(OWN, "own").untracked("NewCo");
        List<Candidate> hit = of(input(filler(25), times(5, newco)), RecommendationType.TRACK_EMERGING_COMPETITOR);
        assertEquals(Map.of("brand", "NewCo"), hit.get(0).target());
        assertEquals(List.of(), of(input(filler(30), times(5, newco)), RecommendationType.TRACK_EMERGING_COMPETITOR));
    }

    @Test
    void candidatesArePerMeasurementLanguage() {
        A de = A.of("how_to");
        de.locale = "de";
        List<Candidate> hit = of(input(filler(30), times(6, de)), RecommendationType.CREATE_FAQ);
        assertEquals(1, hit.size());
        assertEquals("de", hit.get(0).locale());
        assertEquals("create_faq:de:topic=how_to", hit.get(0).key());
    }

    @Test
    void supportIsAtMostThreeAffectedAnswers() {
        Candidate c = of(input(filler(30), times(8, A.of("how_to"))), RecommendationType.CREATE_FAQ).get(0);
        assertEquals(3, c.support().size());
        assertTrue(c.affected().containsAll(c.support()));
        assertEquals(1, c.promptIds().size());
        assertNull(c.secondary());
    }
}
