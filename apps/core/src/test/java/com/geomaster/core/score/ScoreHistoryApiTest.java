package com.geomaster.core.score;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/score/history} over a real Postgres (geo-score T5; REQ-14..REQ-16). */
class ScoreHistoryApiTest extends ScoreTestSupport {

    @Autowired
    ScoreSnapshotJob job;

    String url() {
        return "/v1/projects/" + project + "/score/history";
    }

    void plan(String planId) {
        db.sql("UPDATE account SET plan_id = :p WHERE id = :a").param("p", planId).param("a", s.accountId()).update();
    }

    /** An analysed scan with {@code answers} OpenAI answers; the first {@code hits} name the brand first. */
    UUID analysedScan(int answers, int hits) {
        UUID scan = scan("completed", true);
        for (int i = 1; i <= answers; i++) {
            Unit u = unit(scan, "openai", i, "done", "ext-2");
            if (i <= hits) {
                mention(scan, u, 1, own, 1);
            }
        }
        return scan;
    }

    void openaiModel(UUID scan, String model) {
        db.sql("UPDATE scan SET versions = jsonb_set(versions, '{engines,openai,model}', to_jsonb(CAST(:m AS text))) WHERE id = :s")
                .param("m", model).param("s", scan).update();
    }

    void finishedDaysAgo(UUID scan, int days) {
        db.sql("UPDATE scan SET finished_at = now() - make_interval(days => :d) WHERE id = :s")
                .param("d", days).param("s", scan).update();
    }

    void sweep() {
        while (job.computePending(50) > 0) { }
    }

    @Test
    void emptyUntilASnapshotExists() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.points", hasSize(0)))
                .andExpect(jsonPath("$.markers", hasSize(0)))
                .andExpect(jsonPath("$.historyMonths").value(0))
                .andExpect(jsonPath("$.limitedByPlan").value(false))
                .andExpect(jsonPath("$.projection").value(nullValue()));
    }

    @Test
    void pointsInTimeOrderWithAMarkerOnAModelChange() throws Exception {
        plan("pro");
        UUID first = analysedScan(30, 6);
        UUID second = analysedScan(30, 12);
        UUID third = analysedScan(10, 5);
        openaiModel(third, "gpt-y");
        sweep();

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.historyMonths").value(nullValue()))
                .andExpect(jsonPath("$.limitedByPlan").value(false))
                .andExpect(jsonPath("$.points", hasSize(3)))
                .andExpect(jsonPath("$.points[0].scanId").value(first.toString()))
                .andExpect(jsonPath("$.points[0].formulaVersion").value("geo-1-noT"))
                .andExpect(jsonPath("$.points[0].sufficient").value(true))
                .andExpect(jsonPath("$.points[0].n").value(30))
                .andExpect(jsonPath("$.points[1].scanId").value(second.toString()))
                .andExpect(jsonPath("$.points[1].n").value(60))                    // window of 2 scans
                .andExpect(jsonPath("$.points[2].scanId").value(third.toString()))
                .andExpect(jsonPath("$.points[2].n").value(70))
                .andExpect(jsonPath("$.markers", hasSize(1)))
                .andExpect(jsonPath("$.markers[0].at").value(2))
                .andExpect(jsonPath("$.markers[0].changes", hasSize(1)))
                .andExpect(jsonPath("$.markers[0].changes[0].kind").value("model"))
                .andExpect(jsonPath("$.markers[0].changes[0].engine").value("openai"))
                .andExpect(jsonPath("$.markers[0].changes[0].from").value("gpt-x"))
                .andExpect(jsonPath("$.markers[0].changes[0].to").value("gpt-y"))
                .andExpect(jsonPath("$.projection").value(nullValue()));
    }

    @Test
    void anInsufficientPointHasNoValue() throws Exception {
        plan("pro");
        analysedScan(10, 5);
        sweep();
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.points[0].sufficient").value(false))
                .andExpect(jsonPath("$.points[0].value").value(nullValue()))
                .andExpect(jsonPath("$.points[0].low").value(nullValue()))
                .andExpect(jsonPath("$.points[0].n").value(10));
    }

    @Test
    void thePlanHistoryLimitAndFromBoundThePoints() throws Exception {
        UUID old = analysedScan(30, 6);
        UUID mid = analysedScan(30, 6);
        UUID latest = analysedScan(30, 6);
        sweep();
        finishedDaysAgo(old, 400);
        finishedDaysAgo(mid, 30);
        finishedDaysAgo(latest, 1);

        plan("starter"); // 12 months
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.historyMonths").value(12))
                .andExpect(jsonPath("$.limitedByPlan").value(true))
                .andExpect(jsonPath("$.points", hasSize(2)))
                .andExpect(jsonPath("$.points[0].scanId").value(mid.toString()));

        String from = java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(10).toString();
        mvc.perform(get(url()).param("from", from).header("Authorization", s.token()))
                .andExpect(jsonPath("$.limitedByPlan").value(false))
                .andExpect(jsonPath("$.points", hasSize(1)))
                .andExpect(jsonPath("$.points[0].scanId").value(latest.toString()));

        plan("free"); // latest point only
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.historyMonths").value(0))
                .andExpect(jsonPath("$.limitedByPlan").value(true))
                .andExpect(jsonPath("$.points", hasSize(1)))
                .andExpect(jsonPath("$.points[0].scanId").value(latest.toString()));

        plan("pro"); // unlimited
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.points", hasSize(3)))
                .andExpect(jsonPath("$.points[0].scanId").value(old.toString()));
    }

    @Test
    void rejectsABadFromAndOtherAccounts() throws Exception {
        mvc.perform(get(url()).param("from", "last-week").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("from"));
        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token()))
                .andExpect(status().isNotFound());
    }
}
