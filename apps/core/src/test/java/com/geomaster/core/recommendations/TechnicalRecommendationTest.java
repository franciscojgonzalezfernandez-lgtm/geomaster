package com.geomaster.core.recommendations;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Technical recommendations from the web audit, end to end (web-audit T4, REQ-9). */
class TechnicalRecommendationTest extends RecommendationTestSupport {

    static final String BOTS = "technical:de:check=ai_bots";

    void audit(String botsOutcome, double botsFraction) {
        db.sql("""
                INSERT INTO web_audit (account_id, project_id, trigger, status, version, score, checks, finished_at)
                VALUES (:a, :p, 'schedule', 'done', 'audit-1', 50, CAST(:c AS jsonb), now())
                """).param("a", s.accountId()).param("p", project)
                .param("c", """
                        [{"id":"ai_bots","weight":25,"outcome":"%s","fraction":%s,"evidence":{}},
                         {"id":"llms_txt","weight":10,"outcome":"pass","fraction":1.0,"evidence":{}}]
                        """.formatted(botsOutcome, botsFraction))
                .update();
    }

    @Test
    void aFailedCheckBecomesARecommendationVerifiedByTheNextAudit() throws Exception {
        setUpBrands();
        audit("fail", 0.0);
        seededScan(20, 20);
        sweep();

        Map<String, Object> rec = rec(BOTS);
        assertEquals("technical", rec.get("type"));
        assertEquals("HIGH", rec.get("confidence"));
        assertTrue(rec.get("text").toString().contains("\"source\": \"template\""), rec.get("text").toString());

        db.sql("UPDATE account SET plan_id = 'pro' WHERE id = :a").param("a", s.accountId()).update();
        mvc.perform(patch("/v1/projects/" + project + "/recommendations/" + rec.get("id")).header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"done\"}"))
                .andExpect(status().isOk());

        seededScan(20, 20); // no audit since done: still waiting
        sweep();
        assertEquals("done", rec(BOTS).get("status"));

        audit("pass", 1.0);
        seededScan(20, 20);
        sweep();
        Map<String, Object> after = rec(BOTS);
        assertEquals("verified", after.get("status"));
        assertTrue(after.get("verification").toString().contains("\"checkOutcome\": \"pass\""), after.get("verification").toString());
    }

    @Test
    void aCheckStillFailingIsNoImpact() throws Exception {
        setUpBrands();
        audit("fail", 0.0);
        seededScan(20, 20);
        sweep();
        UUID id = (UUID) rec(BOTS).get("id");
        db.sql("UPDATE account SET plan_id = 'pro' WHERE id = :a").param("a", s.accountId()).update();
        mvc.perform(patch("/v1/projects/" + project + "/recommendations/" + id).header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"done\"}"))
                .andExpect(status().isOk());

        audit("partial", 0.5);
        seededScan(20, 20);
        sweep();
        assertEquals("no_impact", rec(BOTS).get("status"));
    }
}
