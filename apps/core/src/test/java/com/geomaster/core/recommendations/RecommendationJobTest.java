package com.geomaster.core.recommendations;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Generation runs, key merge and dismissed keys over a real Postgres (recommendations T3; REQ-5, REQ-11, REQ-12, REQ-16, REQ-24). */
class RecommendationJobTest extends RecommendationTestSupport {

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

    /** scan-engine REQ-26: a newer key run neither gets a run nor hides the weekly scan's. */
    @Test
    void aKeyRunDoesNotReplaceTheWeeklyScan() {
        setUpBrands();
        UUID weekly = seededScan(20, 20);
        UUID key = seededScan(20, 20);
        db.sql("UPDATE scan SET scope = 'key' WHERE id = :s").param("s", key).update();
        sweep();
        assertEquals("done", runOf(weekly).get("status"));
        assertEquals(0, db.sql("SELECT count(*) FROM recommendation_run WHERE scan_id = :s").param("s", key)
                .query(Integer.class).single());
    }
}
