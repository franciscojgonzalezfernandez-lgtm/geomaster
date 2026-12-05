package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Window and answer facts over a real Postgres (geo-score T2; REQ-7, REQ-8, REQ-16). */
class AnswerFactRepositoryTest extends ScoreTestSupport {

    @Test
    void windowHoldsTheLatestFourAnalysedScansUpToTheEnd() {
        UUID s1 = scan("completed", true);
        UUID s2 = scan("partial", true);
        scan("failed", true);                 // failed scans never count
        UUID s3 = scan("completed", true);
        scan("completed", false);             // not analysed yet
        UUID s4 = scan("completed", true);
        UUID s5 = scan("completed", true);

        ScoreWindow latest = windows.endingAt(s.accountId(), s5).orElseThrow();
        assertEquals(List.of(s2, s3, s4, s5), latest.scans().stream().map(ScoreWindow.Scan::scanId).toList());
        assertEquals(project, latest.projectId());
        assertEquals("partial", latest.scans().getFirst().status());
        assertEquals("ext-2", latest.scans().getFirst().extractorVersion());
        assertEquals("res-2", latest.scans().getFirst().resolverVersion());
        assertEquals("gem-x", latest.scans().getFirst().geminiModel());
        assertNull(latest.scans().getFirst().claudeModel());

        ScoreWindow older = windows.endingAt(s.accountId(), s3).orElseThrow();
        assertEquals(List.of(s1, s2, s3), older.scans().stream().map(ScoreWindow.Scan::scanId).toList());
        assertEquals(s5, windows.latestAnalysedScan(s.accountId(), project).orElseThrow());
    }

    @Test
    void factsCarryMentionsCitationsAndSkipAnswersWithoutData() {
        UUID scan = scan("completed", true);
        UUID rival = competitor("Snowboard Heroes", false);
        UUID other = competitor("Skischule", false);

        Unit a = unit(scan, "openai", 1, "done", "ext-2");
        mention(scan, a, 1, rival, 1);
        mention(scan, a, 2, own, 2);
        mention(scan, a, 3, null, 3);        // untracked
        citation(scan, a, "https://ride-flumserberg.ch/", "own", own);
        citation(scan, a, "https://tripadvisor.ch/x", "third_party", null);

        Unit b = unit(scan, "gemini", 1, "done", "ext-2");
        mention(scan, b, 1, rival, 1);
        mention(scan, b, 2, other, 2);
        citation(scan, b, "https://tripadvisor.ch/y", "third_party", null);

        Unit c = unit(scan, "openai", 2, "done", "ext-2"); // nothing named, nothing cited
        unit(scan, "gemini", 2, "failed", "ext-2");        // without data
        unit(scan, "openai", 3, "done", "ext-1");          // other extractor version: without data
        unit(scan, "gemini", 3, null, null);               // never extracted: without data

        ScoreWindow w = windows.endingAt(s.accountId(), scan).orElseThrow();
        List<AnswerFact> rows = facts.facts(w);
        assertEquals(3, rows.size());
        assertEquals(3, facts.answersWithoutData(w));

        AnswerFact fa = rows.stream().filter(f -> f.unitId().equals(a.id())).findFirst().orElseThrow();
        assertEquals(2, fa.ownPosition());
        assertEquals(Set.of(rival), fa.competitorsMentioned());
        assertEquals(1, fa.untrackedMentions());
        assertTrue(fa.hasCitations() && fa.ownCited());
        assertEquals("pricing", fa.topic());
        assertEquals("m-2026", fa.modelVersion());
        assertEquals(prompt, fa.promptId());

        AnswerFact fb = rows.stream().filter(f -> f.unitId().equals(b.id())).findFirst().orElseThrow();
        assertNull(fb.ownPosition());
        assertEquals(Set.of(rival, other), fb.competitorsMentioned());
        assertTrue(fb.hasCitations());
        assertFalse(fb.ownCited());

        AnswerFact fc = rows.stream().filter(f -> f.unitId().equals(c.id())).findFirst().orElseThrow();
        assertFalse(fc.ownMentioned() || fc.hasCitations());
        assertEquals(0, fc.untrackedMentions());
        assertTrue(fc.competitorsMentioned().isEmpty());

        // The facts feed the calculator: P = 1/3, V = 1/(1+3).
        ScoreResult r = new ScoreCalculator(new ScoreProperties(null, null, null).toWeights(), 200)
                .calculate(rows, own, facts.brands(w).competitors(), null, 1L);
        assertEquals(100.0 / 3, r.axis(Axis.PRESENCE).estimate().value(), 1e-9);
        assertEquals(25.0, r.axis(Axis.SHARE_OF_VOICE).estimate().value(), 1e-9);
    }

    @Test
    void aSameDayRescanThatReusesTheCachedAnswerCountsItOnce() {
        UUID first = scan("completed", true);
        Unit a = unit(first, "openai", 1, "done", "ext-2");
        mention(first, a, 1, own, 1);
        unit(first, "gemini", 1, null, null);                  // without data
        UUID rescan = scan("completed", true);
        reuse(rescan, a);                                       // shared-cache hit: same answer
        reuse(rescan, db.sql("SELECT id FROM scan_unit WHERE scan_id = :s AND engine = 'gemini'")
                .param("s", first).query(UUID.class).single());
        Unit fresh = unit(rescan, "claude", 1, "done", "ext-2"); // a new answer still counts

        ScoreWindow w = windows.endingAt(s.accountId(), rescan).orElseThrow();
        List<AnswerFact> rows = facts.facts(w);
        assertEquals(List.of(a.id(), fresh.id()), rows.stream().map(AnswerFact::unitId).toList());
        assertEquals(1, facts.answersWithoutData(w));
    }

    /** A done cache-hit unit in {@code scan} that points at the answer of {@code original}. */
    private void reuse(UUID scan, Unit original) {
        reuse(scan, original.id());
    }

    private void reuse(UUID scan, UUID originalUnit) {
        db.sql("""
                INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample, status,
                                       llm_call_id, cache_hit)
                SELECT account_id, :s, prompt_id, prompt_version, engine, locale, sample, 'done', llm_call_id, true
                FROM scan_unit WHERE id = :u
                """).param("s", scan).param("u", originalUnit).update();
    }

    @Test
    void brandsKeepDeletedCompetitorsOnlyWhileTheWindowMentionsThem() {
        UUID scan = scan("completed", true);
        UUID active = competitor("Active", false);
        UUID deletedSeen = competitor("Gone but seen", true);
        competitor("Gone unseen", true);
        mention(scan, unit(scan, "openai", 1, "done", "ext-2"), 1, deletedSeen, 1);

        AnswerFactRepository.Brands b = facts.brands(windows.endingAt(s.accountId(), scan).orElseThrow());
        assertEquals(own, b.own());
        assertEquals(List.of(active, deletedSeen), b.competitors());
    }

    @Test
    void anotherAccountSeesNothing() throws Exception {
        UUID scan = scan("completed", true);
        unit(scan, "openai", 1, "done", "ext-2");
        Session stranger = signIn();

        assertTrue(windows.endingAt(stranger.accountId(), scan).isEmpty());
        assertTrue(windows.latestAnalysedScan(stranger.accountId(), project).isEmpty());
        ScoreWindow forged = new ScoreWindow(stranger.accountId(), project, scan,
                windows.endingAt(s.accountId(), scan).orElseThrow().scans());
        assertTrue(facts.facts(forged).isEmpty());
        assertEquals(0, facts.answersWithoutData(forged));
    }

    @Test
    void anUnanalysedEndScanHasNoWindow() {
        UUID scan = scan("completed", false);
        assertTrue(windows.endingAt(s.accountId(), scan).isEmpty());
        assertTrue(windows.latestAnalysedScan(s.accountId(), project).isEmpty());
    }
}
