package com.geomaster.core.score;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Summary and history stay under 300 ms p95 on a Premium-sized window: 250 prompts × 3 engines ×
 * 4 scans = 3,000 answers (geo-score REQ-18, NFR-01). Seeded with set-based SQL. Shared CI runners
 * stall at random, so a read may take up to {@link #BATCHES} batches to meet the budget: a stall
 * spoils one batch, a real regression spoils them all.
 */
class ScoreReadPerformanceTest extends ScoreTestSupport {

    static final int PROMPTS = 250;
    static final int SCANS = 4;
    static final long P95_BUDGET_MS = 300;
    static final int WARM_UP = 20;
    static final int RUNS = 40;
    static final int BATCHES = 3;

    @Autowired
    ScoreSnapshotJob job;

    void seedPremiumWindow(UUID rival) {
        db.sql("""
                INSERT INTO prompt (account_id, project_id, locale, topic)
                SELECT :a, :p, (ARRAY['en','de','fr','es'])[1 + g % 4],
                       (ARRAY['reviews','pricing','use_cases','alternatives','how_to','comparison'])[1 + g % 6]
                FROM generate_series(2, :n) g
                """).param("a", s.accountId()).param("p", project).param("n", PROMPTS).update();
        db.sql("""
                INSERT INTO prompt_version (prompt_id, version, account_id, text)
                SELECT id, 1, account_id, 'q' FROM prompt WHERE project_id = :p AND id <> :first
                """).param("p", project).param("first", prompt).update();

        for (int i = 0; i < SCANS; i++) {
            UUID scan = scan("completed", true);
            String key = scan + ":";
            db.sql("""
                    INSERT INTO llm_call (cache_key, engine, model, model_version, locale, prompt_sha256, answer_text,
                                          cost_chf, price_version, latency_ms)
                    SELECT :k || p.id || ':' || e, e, 'm', 'm-2026', p.locale, repeat('a', 64), 'answer', 0.01, 't', 5
                    FROM prompt p CROSS JOIN unnest(ARRAY['openai','gemini','claude']) e
                    WHERE p.project_id = :p
                    """).param("k", key).param("p", project).update();
            db.sql("""
                    INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample, status, llm_call_id)
                    SELECT :a, :s, p.id, 1, c.engine, p.locale, 1, 'done', c.id
                    FROM prompt p JOIN llm_call c ON c.cache_key = :k || p.id || ':' || c.engine
                    WHERE p.project_id = :p
                    """).param("a", s.accountId()).param("s", scan).param("k", key).param("p", project).update();
            db.sql("""
                    INSERT INTO answer_extraction (llm_call_id, extractor_version, status, model, price_version, finished_at)
                    SELECT llm_call_id, 'ext-2', 'done', 'h', 't', now() FROM scan_unit WHERE scan_id = :s
                    """).param("s", scan).update();
            // Every answer names the rival; one in three names the brand first.
            db.sql("""
                    WITH x AS (
                        SELECT u.id AS unit_id, ae.id AS extraction_id, row_number() OVER (ORDER BY u.id) AS rn
                        FROM scan_unit u JOIN answer_extraction ae ON ae.llm_call_id = u.llm_call_id
                        WHERE u.scan_id = :s),
                    m AS (
                        SELECT unit_id, extraction_id, 1 AS ordinal, :own AS brand_id, 1 AS position FROM x WHERE rn % 3 = 0
                        UNION ALL
                        SELECT unit_id, extraction_id, 2, :rival, 2 FROM x),
                    ab AS (
                        INSERT INTO answer_brand (extraction_id, ordinal, name, normalized, sentiment, recommended, evidence, position)
                        SELECT extraction_id, ordinal, 'n', 'n', 'neutral', false, 'n', position FROM m)
                    INSERT INTO scan_mention (account_id, scan_id, scan_unit_id, extraction_id, ordinal, brand_id, extracted_name,
                                              position, sentiment, recommended, resolver_version)
                    SELECT :a, :s, unit_id, extraction_id, ordinal, brand_id, 'n', position, 'neutral', false, 'res-2' FROM m
                    """).param("s", scan).param("own", own).param("rival", rival).param("a", s.accountId()).update();
        }
    }

    void assertP95WithinBudget(String name, String url) throws Exception {
        for (int i = 0; i < WARM_UP; i++) {
            timeMillis(url);
        }
        List<Long> p95s = new ArrayList<>();
        while (p95s.size() < BATCHES) {
            long p95 = p95Millis(url);
            p95s.add(p95);
            if (p95 < P95_BUDGET_MS) {
                break;
            }
        }
        System.out.printf("score p95 ms: %s=%s%n", name, p95s);
        assertThat(p95s.getLast()).as("%s p95 ms, per batch %s", name, p95s).isLessThan(P95_BUDGET_MS);
    }

    long p95Millis(String url) throws Exception {
        List<Long> times = new ArrayList<>();
        for (int i = 0; i < RUNS; i++) {
            times.add(timeMillis(url));
        }
        Collections.sort(times);
        return times.get((int) Math.ceil(0.95 * RUNS) - 1);
    }

    long timeMillis(String url) throws Exception {
        long start = System.nanoTime();
        mvc.perform(get(url).header("Authorization", s.token())).andExpect(status().isOk());
        return (System.nanoTime() - start) / 1_000_000;
    }

    @Test
    void summaryAndHistoryServeAPremiumWindowUnder300MsP95() throws Exception {
        db.sql("UPDATE account SET plan_id = 'premium' WHERE id = :a").param("a", s.accountId()).update();
        seedPremiumWindow(competitor("Rival", false));
        while (job.computePending(50) > 0) { }
        // The bulk seed outruns autovacuum. With statistics from nearly empty tables the planner expects one
        // answer and rescans prompt, scan and brand once per answer; production tables are analysed.
        db.sql("ANALYZE").update();

        String summary = "/v1/projects/" + project + "/score";
        mvc.perform(get(summary).header("Authorization", s.token()))
                .andExpect(jsonPath("$.answers").value(PROMPTS * 3 * SCANS))
                .andExpect(jsonPath("$.window.length()").value(SCANS));

        assertP95WithinBudget("summary", summary);
        assertP95WithinBudget("filtered summary", summary + "?engine=gemini&locale=de");
        assertP95WithinBudget("history", summary + "/history");
    }
}
