package com.geomaster.core.recommendations;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Baseline on done, the decision after later scans, and the history projection (recommendations T6; REQ-13..REQ-15, REQ-19). */
class RecommendationVerificationTest extends RecommendationTestSupport {

    /** An analysed scan whose how-to answers now name the own brand first ({@code fixed} of them). */
    UUID laterScan(int pricing, int howToAnswers, int fixed) {
        UUID pricingPrompt = prompt;
        UUID scan = scan("completed", true);
        for (int i = 0; i < pricing; i++) {
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, own, 1);
        }
        prompt = howTo;
        for (int i = 0; i < howToAnswers; i++) {
            Unit u = unit(scan, i % 2 == 0 ? "openai" : "gemini", i + 1, "done", "ext-2");
            mention(scan, u, 1, i < fixed ? own : rival, 1);
        }
        prompt = pricingPrompt;
        return scan;
    }

    UUID markDone() throws Exception {
        db.sql("UPDATE account SET plan_id = 'pro' WHERE id = :a").param("a", s.accountId()).update();
        UUID id = (UUID) rec(FAQ).get("id");
        mvc.perform(patch("/v1/projects/" + project + "/recommendations/" + id).header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"done\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification").value(nullValue()));
        return id;
    }

    @Test
    void doneStoresTheBaselineAndAClearGainIsVerified() throws Exception {
        setUpBrands();
        seededScan(20, 20);
        sweep();
        UUID id = markDone();
        Map<String, Object> row = rec(FAQ);
        assertTrue(row.get("baseline").toString().contains("\"n\": 20"), row.get("baseline").toString());
        assertTrue(row.get("baseline").toString().contains("\"hits\": 0"));

        laterScan(20, 20, 14);
        sweep();

        assertEquals("verified", rec(FAQ).get("status"));
        mvc.perform(get("/v1/projects/" + project + "/recommendations/" + id).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verification.outcome").value("verified"))
                .andExpect(jsonPath("$.verification.before.n").value(20))
                .andExpect(jsonPath("$.verification.before.value").value(0.0))
                .andExpect(jsonPath("$.verification.after.hits").value(14))
                .andExpect(jsonPath("$.verification.diffLow", greaterThan(0.0)))
                .andExpect(jsonPath("$.verification.scans").value(1));
    }

    @Test
    void noChangeIsNoImpact() throws Exception {
        setUpBrands();
        seededScan(20, 20);
        sweep();
        markDone();
        laterScan(20, 20, 1);
        sweep();
        assertEquals("no_impact", rec(FAQ).get("status"));
    }

    @Test
    void fewAnswersWaitThenPoolUpToThreeScans() throws Exception {
        setUpBrands();
        seededScan(20, 20);
        sweep();
        markDone();
        laterScan(30, 4, 4);
        sweep();
        Map<String, Object> row = rec(FAQ);
        assertEquals("done", row.get("status"));
        assertTrue(row.get("verification").toString().contains("\"outcome\": \"waiting\""), row.get("verification").toString());
        laterScan(30, 4, 4);
        sweep();
        assertEquals("done", rec(FAQ).get("status"));
        laterScan(30, 4, 4);
        sweep();
        assertEquals("verified", rec(FAQ).get("status"));
        assertTrue(rec(FAQ).get("verification").toString().contains("\"scans\": 3"));
    }

    @Test
    void historyProjectsTheOpenRecommendations() throws Exception {
        setUpBrands();
        seededScan(20, 20);
        sweep();
        double low = db.sql("SELECT sum(points_low) FROM recommendation WHERE project_id = :p AND status = 'open'")
                .param("p", project).query(Double.class).single();
        mvc.perform(get("/v1/projects/" + project + "/score/history").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projection.steps").value(4))
                .andExpect(jsonPath("$.projection.low", greaterThan(0.0)))
                .andExpect(jsonPath("$.projection.high", greaterThan(low)));
    }
}
