package com.geomaster.core.recommendations;

import com.geomaster.core.score.ScoreSnapshotJob;
import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Generation runs, key merge and dismissed keys over a real Postgres (recommendations T3; REQ-5, REQ-11, REQ-12, REQ-16, REQ-24). */
class RecommendationJobTest extends ScoreTestSupport {

    static final String FAQ = "create_faq:de:topic=how_to";

    @Autowired
    RecommendationJob job;

    @Autowired
    ScoreSnapshotJob scores;

    UUID rival;
    UUID howTo;

    UUID prompt(String topic) {
        UUID p = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', :t) RETURNING id")
                .param("a", s.accountId()).param("p", project).param("t", topic).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, 'Wie?')")
                .param("pr", p).param("a", s.accountId()).update();
        return p;
    }

    /** An analysed scan: {@code named} pricing answers naming the brand first, {@code lost} how-to answers led by a rival. */
    UUID seededScan(int named, int lost) {
        UUID pricing = prompt;
        UUID scan = scan("completed", true);
        for (int i = 0; i < named; i++) {
            prompt = pricing;
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, own, 1);
            citation(scan, u, "https://ride-flumserberg.ch/" + i, "ride-flumserberg.ch", "own", own);
        }
        for (int i = 0; i < lost; i++) {
            prompt = howTo;
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, rival, 1);
            db.sql("UPDATE llm_call SET answer_text = :t WHERE id = (SELECT llm_call_id FROM scan_unit WHERE id = :u)")
                    .param("t", "Zum Snowboarden lernen empfehle ich Snowboard Heroes in Flumserberg, mit Kursen ab 9 Uhr.")
                    .param("u", u.id()).update();
        }
        prompt = pricing;
        return scan;
    }

    void sweep() {
        while (scores.computePending(50) > 0) { }
        while (job.runPending(50) > 0) { }
    }

    Map<String, Object> rec(String key) {
        return db.sql("SELECT * FROM recommendation WHERE project_id = :p AND key = :k")
                .param("p", project).param("k", key).query().singleRow();
    }

    List<String> keys() {
        return db.sql("SELECT key FROM recommendation WHERE project_id = :p ORDER BY key")
                .param("p", project).query(String.class).list();
    }

    Map<String, Object> runOf(UUID scan) {
        return db.sql("SELECT * FROM recommendation_run WHERE scan_id = :s").param("s", scan).query().singleRow();
    }

    void setUpBrands() {
        rival = competitor("Snowboard Heroes", false);
        howTo = prompt("how_to");
    }

    @Test
    void generatesOncePerScanWithNumbersAndExcerpts() {
        setUpBrands();
        UUID scan = seededScan(20, 20);
        sweep();
        sweep();

        Map<String, Object> run = runOf(scan);
        assertEquals("done", run.get("status"));
        assertEquals(1, ((Number) run.get("attempts")).intValue());
        assertTrue(keys().contains(FAQ), keys().toString());
        assertTrue(keys().stream().anyMatch(k -> k.startsWith("close_competitor_gap:de:")), keys().toString());

        Map<String, Object> faq = rec(FAQ);
        assertEquals("open", faq.get("status"));
        assertEquals(1, faq.get("scans_open"));
        assertEquals(scan, faq.get("first_scan_id"));
        assertTrue(faq.get("text").toString().contains("\"source\": \"template\""));
        assertTrue(faq.get("affected").toString().contains("\"answers\": 20"), faq.get("affected").toString());
        String evidence = faq.get("evidence").toString();
        assertTrue(evidence.contains("Snowboard Heroes") || evidence.contains("Flumserberg"), evidence);
        assertTrue(((java.math.BigDecimal) faq.get("points_high")).doubleValue()
                >= ((java.math.BigDecimal) faq.get("points_low")).doubleValue());
    }

    @Test
    void laterScanMergesByKeyAndDismissedStaysDismissed() {
        setUpBrands();
        UUID first = seededScan(20, 20);
        sweep();
        String gap = keys().stream().filter(k -> k.startsWith("close_competitor_gap:")).findFirst().orElseThrow();
        db.sql("UPDATE recommendation SET status = 'dismissed' WHERE project_id = :p AND key = :k")
                .param("p", project).param("k", gap).update();
        int before = keys().size();

        UUID second = seededScan(20, 20);
        sweep();

        assertEquals(before, keys().size());
        Map<String, Object> faq = rec(FAQ);
        assertEquals(2, faq.get("scans_open"));
        assertEquals(first, faq.get("first_scan_id"));
        assertEquals(second, faq.get("last_scan_id"));
        Map<String, Object> dismissed = rec(gap);
        assertEquals("dismissed", dismissed.get("status"));
        assertEquals(1, dismissed.get("scans_open"));
        assertEquals(first, dismissed.get("last_scan_id"));
    }

    @Test
    void windowBelowThirtyAnswersIsSkippedWithAReason() {
        setUpBrands();
        UUID scan = seededScan(10, 10);
        sweep();
        Map<String, Object> run = runOf(scan);
        assertEquals("skipped", run.get("status"));
        assertEquals("insufficient_data", run.get("reason"));
        assertEquals(List.of(), keys());
    }

    @Test
    void onlyTheLatestAnalysedScanOfAProjectGetsARun() {
        setUpBrands();
        UUID old = seededScan(20, 20);
        UUID latest = seededScan(20, 20);
        sweep();
        assertEquals(0, db.sql("SELECT count(*) FROM recommendation_run WHERE scan_id = :s").param("s", old)
                .query(Integer.class).single());
        assertEquals("done", runOf(latest).get("status"));
    }
}
