package com.geomaster.core.score;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Window and answer facts over a real Postgres (geo-score T2; REQ-7, REQ-8, REQ-16). */
class AnswerFactRepositoryTest extends ApiTestSupport {

    static final String VERSIONS = """
            {"engines": {"openai": {"model": "gpt-x", "priceVersion": "t"}, "gemini": {"model": "gem-x", "priceVersion": "t"}},
             "extractor": {"version": "ext-2", "fingerprint": "f"}, "resolver": "res-2"}""";

    @Autowired
    WindowLoader windows;

    @Autowired
    AnswerFactRepository facts;

    Session s;
    UUID project;
    UUID own;
    UUID prompt;
    int minute;

    @BeforeEach
    void setUp() throws Exception {
        s = signIn();
        project = idOf(createProject(s, "{\"domain\":\"ride-flumserberg.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated()));
        own = db.sql("SELECT id FROM brand WHERE project_id = :p AND kind = 'own'").param("p", project).query(UUID.class).single();
        prompt = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', 'pricing') RETURNING id")
                .param("a", s.accountId()).param("p", project).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, 'Preise?')")
                .param("pr", prompt).param("a", s.accountId()).update();
    }

    /** A finished scan, {@code minute} minutes after an anchor so the order is fixed. */
    UUID scan(String status, boolean analysed) {
        minute++;
        return db.sql("""
                INSERT INTO scan (account_id, project_id, status, trigger, samples, versions, finished_at, analysed_at)
                VALUES (:a, :p, :st, 'schedule', 1, CAST(:v AS jsonb),
                        timestamptz '2026-12-01 08:00Z' + make_interval(mins => :m),
                        CASE WHEN :an THEN now() END) RETURNING id
                """).param("a", s.accountId()).param("p", project).param("st", status).param("v", VERSIONS)
                .param("m", minute).param("an", analysed).query(UUID.class).single();
    }

    record Unit(UUID id, UUID extraction) {}

    /** A done unit with its answer and, unless {@code extraction} is null, an extraction in that state and version. */
    Unit unit(UUID scan, String engine, int sample, String extractionStatus, String extractorVersion) {
        UUID call = db.sql("""
                INSERT INTO llm_call (cache_key, engine, model, model_version, locale, prompt_sha256, answer_text, cost_chf, price_version, latency_ms)
                VALUES (:k, :e, 'm', 'm-2026', 'de', repeat('a', 64), 'answer', 0.01, 't', 5) RETURNING id
                """).param("k", UUID.randomUUID().toString()).param("e", engine).query(UUID.class).single();
        UUID unit = db.sql("""
                INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample, status, llm_call_id)
                VALUES (:a, :s, :p, 1, :e, 'de', :n, 'done', :c) RETURNING id
                """).param("a", s.accountId()).param("s", scan).param("p", prompt).param("e", engine).param("n", sample)
                .param("c", call).query(UUID.class).single();
        UUID ext = extractionStatus == null ? null : db.sql("""
                INSERT INTO answer_extraction (llm_call_id, extractor_version, status, status_reason, model, price_version, finished_at)
                VALUES (:c, :v, :st, CASE WHEN :st = 'failed' THEN 'refused' END, 'h', 't', now()) RETURNING id
                """).param("c", call).param("v", extractorVersion).param("st", extractionStatus).query(UUID.class).single();
        return new Unit(unit, ext);
    }

    void mention(UUID scan, Unit u, int ordinal, UUID brand, int position) {
        db.sql("""
                INSERT INTO answer_brand (extraction_id, ordinal, name, normalized, sentiment, recommended, evidence, position)
                VALUES (:e, :o, 'n', 'n', 'neutral', false, 'n', :pos)
                """).param("e", u.extraction()).param("o", ordinal).param("pos", position).update();
        db.sql("""
                INSERT INTO scan_mention (account_id, scan_id, scan_unit_id, extraction_id, ordinal, brand_id, extracted_name,
                                          position, sentiment, recommended, resolver_version)
                VALUES (:a, :s, :u, :e, :o, :b, 'n', :pos, 'neutral', false, 'res-2')
                """).param("a", s.accountId()).param("s", scan).param("u", u.id()).param("e", u.extraction())
                .param("o", ordinal).param("b", brand).param("pos", position).update();
    }

    void citation(UUID scan, Unit u, String url, String cls, UUID brand) {
        db.sql("""
                INSERT INTO scan_citation (account_id, scan_id, scan_unit_id, url, domain, source, class, brand_id, resolver_version)
                VALUES (:a, :s, :u, :url, 'd.ch', 'provider', :c, :b, 'res-2')
                """).param("a", s.accountId()).param("s", scan).param("u", u.id()).param("url", url).param("c", cls)
                .param("b", brand).update();
    }

    UUID competitor(String name, boolean deleted) {
        return db.sql("""
                INSERT INTO brand (account_id, project_id, kind, name, deleted_at)
                VALUES (:a, :p, 'competitor', :n, CASE WHEN :d THEN now() END) RETURNING id
                """).param("a", s.accountId()).param("p", project).param("n", name).param("d", deleted)
                .query(UUID.class).single();
    }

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
