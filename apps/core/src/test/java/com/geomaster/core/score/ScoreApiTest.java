package com.geomaster.core.score;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/score} over a real Postgres (geo-score T4; REQ-11..REQ-13, REQ-16). */
class ScoreApiTest extends ScoreTestSupport {

    @Autowired
    ScoreSnapshotJob job;

    String url() {
        return "/v1/projects/" + project + "/score";
    }

    /**
     * One analysed scan with 40 answers: 24 OpenAI (12 name the brand first), 16 Gemini (none do);
     * every answer names the rival.
     */
    UUID seed(UUID rival) {
        UUID scan = scan("completed", true);
        for (int i = 1; i <= 40; i++) {
            boolean openai = i <= 24;
            Unit u = unit(scan, openai ? "openai" : "gemini", i, "done", "ext-2");
            if (openai && i % 2 == 0) {
                mention(scan, u, 1, own, 1);
                mention(scan, u, 2, rival, 2);
            } else {
                mention(scan, u, 1, rival, 1);
            }
        }
        unit(scan, "gemini", 41, "failed", "ext-2");
        return scan;
    }

    @Test
    void noDataBeforeTheFirstAnalysedScanAndScanningWhileOneRuns() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("no_data"))
                .andExpect(jsonPath("$.score.value").value(nullValue()))
                .andExpect(jsonPath("$.axes", hasSize(0)));

        db.sql("INSERT INTO scan (account_id, project_id, status, trigger, samples) VALUES (:a, :p, 'running', 'manual', 1)")
                .param("a", s.accountId()).param("p", project).update();
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.state").value("scanning"));
    }

    @Test
    void returnsTheScoreAxesEnginesAndShareOfVoice() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        UUID scan = seed(rival);

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.windowEndScanId").value(scan.toString()))
                .andExpect(jsonPath("$.formulaVersion").value("geo-1-noT"))
                .andExpect(jsonPath("$.window", hasSize(1)))
                .andExpect(jsonPath("$.answers").value(40))
                .andExpect(jsonPath("$.answersWithoutData").value(1))
                .andExpect(jsonPath("$.minAnswers").value(30))
                .andExpect(jsonPath("$.score.sufficient").value(true))
                .andExpect(jsonPath("$.axes[0].axis").value("presence"))
                .andExpect(jsonPath("$.axes[0].estimate.value").value(30.0))     // 12 of 40
                .andExpect(jsonPath("$.axes[1].axis").value("prominence"))
                .andExpect(jsonPath("$.axes[1].status").value("insufficient"))    // 12 mentions < 30
                .andExpect(jsonPath("$.axes[1].estimate.value").value(nullValue()))
                .andExpect(jsonPath("$.axes[1].estimate.n").value(12))
                .andExpect(jsonPath("$.axes[4].axis").value("technical"))
                .andExpect(jsonPath("$.axes[4].status").value("pending"))
                .andExpect(jsonPath("$.engines[0].engine").value("gemini"))
                .andExpect(jsonPath("$.engines[0].model").value("gem-x"))
                .andExpect(jsonPath("$.engines[0].answers").value(16))
                .andExpect(jsonPath("$.engines[0].hits").value(0))
                .andExpect(jsonPath("$.engines[1].hits").value(12))
                .andExpect(jsonPath("$.shareOfVoice[0].kind").value("own"))
                .andExpect(jsonPath("$.shareOfVoice[0].name").value("Ride Flumserberg"))
                .andExpect(jsonPath("$.shareOfVoice[0].mentions").value(12))
                .andExpect(jsonPath("$.shareOfVoice[1].name").value("Snowboard Heroes"))
                .andExpect(jsonPath("$.shareOfVoice[1].share.value").value(76.9))  // 40 of 52
                .andExpect(jsonPath("$.versions.extractor").value("ext-2"))
                .andExpect(jsonPath("$.versions.models.openai").value("gpt-x"));
    }

    @Test
    void unfilteredSummaryMatchesTheStoredSnapshot() throws Exception {
        UUID scan = seed(competitor("Rival", false));
        while (job.computePending(50) > 0) { }
        Map<String, Object> row = db.sql("SELECT score, score_low, score_high FROM score_snapshot WHERE scan_id = :s")
                .param("s", scan).query().singleRow();

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.score.value").value(oneDecimal(row.get("score"))))
                .andExpect(jsonPath("$.score.low").value(oneDecimal(row.get("score_low"))))
                .andExpect(jsonPath("$.score.high").value(oneDecimal(row.get("score_high"))));
    }

    static double oneDecimal(Object stored) {
        return ((BigDecimal) stored).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    @Test
    void filtersNarrowTheAnswersAndKeepTheSufficiencyRule() throws Exception {
        seed(competitor("Rival", false));
        mvc.perform(get(url()).param("engine", "gemini").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filters.engine").value("gemini"))
                .andExpect(jsonPath("$.answers").value(16))
                .andExpect(jsonPath("$.answersWithoutData").value(1))
                .andExpect(jsonPath("$.engines", hasSize(1)))
                .andExpect(jsonPath("$.score.sufficient").value(false))
                .andExpect(jsonPath("$.score.value").value(nullValue()))
                .andExpect(jsonPath("$.score.n").value(16));
        mvc.perform(get(url()).param("locale", "fr").header("Authorization", s.token()))
                .andExpect(jsonPath("$.answers").value(0))
                .andExpect(jsonPath("$.score.n").value(0));
    }

    @Test
    void rejectsUnknownFiltersAndOtherAccounts() throws Exception {
        mvc.perform(get(url()).param("engine", "perplexity").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("engine"));
        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token()))
                .andExpect(status().isNotFound());
    }
}
