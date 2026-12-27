package com.geomaster.core.score;

import com.geomaster.core.extraction.ScanAnalyser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Snapshot sweep, idempotency and invalidation over a real Postgres (geo-score T3; REQ-1, REQ-8..REQ-10). */
class ScoreSnapshotJobTest extends ScoreTestSupport {

    @Autowired
    ScoreSnapshotJob job;

    @Autowired
    ScoreSnapshotRepository snapshots;

    @Autowired
    ScanAnalyser analyser;

    /** Run the sweep until nothing is pending (other test classes share the database). */
    void sweep() {
        while (job.computePending(50) > 0) { }
    }

    Map<String, Object> snapshotOf(UUID scan) {
        return db.sql("SELECT * FROM score_snapshot WHERE scan_id = :s").param("s", scan).query().singleRow();
    }

    int snapshotCount(UUID scan) {
        return db.sql("SELECT count(*) FROM score_snapshot WHERE scan_id = :s").param("s", scan).query(Integer.class).single();
    }

    /** One scan: an OpenAI answer naming the brand first and citing it, a Gemini answer naming a rival, one failed extraction. */
    UUID seededScan(UUID rival) {
        UUID scan = scan("completed", true);
        Unit a = unit(scan, "openai", 1, "done", "ext-2");
        mention(scan, a, 1, own, 1);
        mention(scan, a, 2, rival, 2);
        citation(scan, a, "https://ride-flumserberg.ch/", "own", own);
        Unit b = unit(scan, "gemini", 1, "done", "ext-2");
        mention(scan, b, 1, rival, 1);
        unit(scan, "openai", 2, "failed", "ext-2");
        return scan;
    }

    @Test
    void storesTheSnapshotOfAnAnalysedScanOnce() {
        UUID rival = competitor("Snowboard Heroes", false);
        UUID scan = seededScan(rival);

        sweep();
        Map<String, Object> row = snapshotOf(scan);
        assertEquals("geo-1-noT", row.get("formula_version"));
        assertEquals(2, row.get("answers"));
        assertEquals(1, row.get("answers_without_data"));
        assertEquals(new BigDecimal("50.00"), row.get("p"));       // 1 of 2 answers
        assertEquals(new BigDecimal("100.00"), row.get("r"));      // position 1
        assertEquals(new BigDecimal("33.33"), row.get("v"));       // 1 of 3 tracked mentions
        assertEquals(new BigDecimal("100.00"), row.get("a"));      // 1 of 1 answers with citations
        assertNull(row.get("t"));
        assertEquals(2, row.get("score_n"));
        assertTrue(row.get("versions").toString().contains("\"extractor\": \"ext-2\""));
        assertTrue(row.get("versions").toString().contains("\"gemini\": \"gem-x\""));

        UUID id = (UUID) row.get("id");
        List<Map<String, Object>> engines = db.sql("SELECT engine, model, answers, hits FROM score_snapshot_engine WHERE snapshot_id = :id ORDER BY engine")
                .param("id", id).query().listOfRows();
        assertEquals(List.of("gemini", "openai"), engines.stream().map(e -> e.get("engine")).toList());
        assertEquals("gpt-x", engines.get(1).get("model"));
        assertEquals(1, engines.get(1).get("hits"));
        Map<UUID, Integer> brands = new HashMap<>();
        db.sql("SELECT brand_id, mentions FROM score_snapshot_brand WHERE snapshot_id = :id").param("id", id)
                .query((rs, i) -> brands.put(rs.getObject(1, UUID.class), rs.getInt(2))).list();
        assertEquals(Map.of(own, 1, rival, 2), brands);

        sweep();
        assertEquals(1, snapshotCount(scan));
        assertEquals(id, snapshotOf(scan).get("id")); // nothing pending: not rewritten
    }

    @Test
    void replacingKeepsOneSnapshotPerScanAndFormula() {
        UUID scan = seededScan(competitor("Rival", false));
        sweep();
        ScoreWindow w = windows.endingAt(s.accountId(), scan).orElseThrow();
        ScoreCalculator calc = new ScoreCalculator(new ScoreProperties(null, null, null).toWeights(), 200);
        AnswerFactRepository.Brands b = facts.brands(w);
        ScoreResult r = calc.calculate(facts.facts(w), b.own(), b.competitors(), null, 1L);
        snapshots.replace(w, calc.weights(), r, 0, "{}");
        snapshots.replace(w, calc.weights(), r, 0, "{}");
        assertEquals(1, snapshotCount(scan));
    }

    @Test
    void eachScanGetsTheSnapshotOfItsOwnWindow() {
        UUID rival = competitor("Rival", false);
        UUID[] scans = new UUID[5];
        for (int i = 0; i < 5; i++) {
            scans[i] = seededScan(rival);
        }
        sweep();
        assertEquals(List.of(scans[1], scans[2], scans[3], scans[4]), List.of(windowIds(scans[4])));
        assertEquals(8, snapshotOf(scans[4]).get("answers"));
        assertEquals(List.of(scans[0]), List.of(windowIds(scans[0])));
    }

    UUID[] windowIds(UUID scan) {
        return db.sql("SELECT window_scan_ids FROM score_snapshot WHERE scan_id = :s").param("s", scan)
                .query((rs, i) -> (UUID[]) rs.getArray(1).getArray()).single();
    }

    @Test
    void reResolvingAScanRecomputesEveryWindowThatHoldsIt() {
        UUID rival = competitor("Rival", false);
        UUID first = seededScan(rival);
        UUID second = seededScan(rival);
        UUID other = seededScan(rival);
        sweep();
        assertEquals(new BigDecimal("50.00"), snapshotOf(second).get("p"));

        // The seeded answer_brand names ("n") match no brand, so re-resolution turns every mention untracked.
        db.sql("UPDATE scan SET brands_version = 0 WHERE project_id = :p").param("p", project).update();
        db.sql("UPDATE project SET brands_version = brands_version + 1 WHERE id = :p").param("p", project).update();
        db.sql("UPDATE scan SET brands_version = 1 WHERE id IN (:a, :b)").param("a", second).param("b", other).update();
        while (analyser.reResolveStale(50) > 0) { }   // re-resolves only `first`
        assertEquals(0, snapshotCount(first));
        assertEquals(0, snapshotCount(second));       // its window holds `first`
        assertEquals(0, snapshotCount(other));        // so does this one's

        sweep();
        assertEquals(new BigDecimal("0.00"), snapshotOf(first).get("p"));
        assertEquals(new BigDecimal("25.00"), snapshotOf(second).get("p")); // 1 of 4 answers left naming the brand
        assertEquals(new BigDecimal("33.33"), snapshotOf(other).get("p"));  // 2 of 6
    }

    void audit(double score) {
        db.sql("""
                INSERT INTO web_audit (account_id, project_id, trigger, status, version, score, checks, finished_at)
                VALUES (:a, :p, 'schedule', 'done', 'audit-1', :s, '[]'::jsonb, now())
                """).param("a", s.accountId()).param("p", project).param("s", score).update();
    }

    @Test
    void aWebAuditBecomesTheTechnicalAxisOfTheLatestScanOnly() {
        UUID rival = competitor("Rival", false);
        UUID older = seededScan(rival);
        UUID latest = seededScan(rival);
        sweep();
        assertEquals("geo-1-noT", snapshotOf(latest).get("formula_version"));

        audit(80);
        sweep();
        Map<String, Object> row = snapshotOf(latest);
        assertEquals("geo-1", row.get("formula_version"));
        assertEquals(new BigDecimal("80.00"), row.get("t"));
        assertTrue(row.get("versions").toString().contains("\"audit-1\""));
        assertEquals(1, snapshotCount(latest));
        assertEquals("geo-1-noT", snapshotOf(older).get("formula_version")); // history keeps what was known

        UUID next = seededScan(rival);
        audit(60);
        sweep();
        assertEquals(new BigDecimal("60.00"), snapshotOf(next).get("t"));
        assertEquals(new BigDecimal("80.00"), snapshotOf(latest).get("t")); // not recomputed: it already has T
    }

    /** Key runs would weigh the key prompts double (scan-engine REQ-26). */
    @Test
    void keyRunsStayOutOfTheWindowAndGetNoSnapshot() {
        UUID rival = competitor("Snowboard Heroes", false);
        UUID first = seededScan(rival);
        UUID key = seededScan(rival);
        db.sql("UPDATE scan SET scope = 'key' WHERE id = :s").param("s", key).update();
        sweep();
        assertEquals(0, snapshotCount(key));
        assertEquals(first, windows.latestAnalysedScan(s.accountId(), project).orElseThrow());
        assertTrue(windows.endingAt(s.accountId(), key).isEmpty());

        UUID second = seededScan(rival);
        sweep();
        assertEquals(List.of(first, second), List.of(windows.endingAt(s.accountId(), second).orElseThrow().scanIds()));
        assertEquals(4, snapshotOf(second).get("answers"));
    }
}
