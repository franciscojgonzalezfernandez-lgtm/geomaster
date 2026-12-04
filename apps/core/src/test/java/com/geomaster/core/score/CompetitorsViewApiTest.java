package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/score/competitors} over a real Postgres (dashboard T6; REQ-5, REQ-7, REQ-8). */
class CompetitorsViewApiTest extends ScoreTestSupport {

    String url() {
        return "/v1/projects/" + project + "/score/competitors";
    }

    /**
     * 40 answers: 24 OpenAI, of which 12 name the brand first and the rival second; every other answer
     * (12 OpenAI, 16 Gemini) names only the rival. Voice = 12 own + 40 rival mentions = 52.
     */
    void seed(UUID rival) {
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
    }

    @Test
    void emptyBeforeTheFirstAnalysedScan() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("no_data"))
                .andExpect(jsonPath("$.brands", hasSize(0)));
    }

    @Test
    void returnsMentionRatePositionAndShareOverallPerEngineAndPerLanguage() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        seed(rival);

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.answers").value(40))
                .andExpect(jsonPath("$.brands", hasSize(2)))
                .andExpect(jsonPath("$.brands[0].kind").value("own"))
                .andExpect(jsonPath("$.brands[0].overall.mentions").value(12))
                .andExpect(jsonPath("$.brands[0].overall.mentionRate.value").value(30.0))
                .andExpect(jsonPath("$.brands[0].overall.meanPosition").value(1.0))
                .andExpect(jsonPath("$.brands[0].overall.share.value").value(23.1))   // 12 of 52
                .andExpect(jsonPath("$.brands[1].brandId").value(rival.toString()))
                .andExpect(jsonPath("$.brands[1].name").value("Snowboard Heroes"))
                .andExpect(jsonPath("$.brands[1].overall.mentions").value(40))
                .andExpect(jsonPath("$.brands[1].overall.mentionRate.value").value(100.0))
                .andExpect(jsonPath("$.brands[1].overall.meanPosition").value(1.3))   // (12×2 + 28×1) / 40
                .andExpect(jsonPath("$.brands[1].overall.share.value").value(76.9))
                .andExpect(jsonPath("$.brands[0].byEngine", hasSize(2)))
                .andExpect(jsonPath("$.brands[0].byEngine[0].key").value("openai"))
                .andExpect(jsonPath("$.brands[0].byEngine[0].figures.answers").value(24))
                .andExpect(jsonPath("$.brands[0].byEngine[0].figures.mentions").value(12))
                .andExpect(jsonPath("$.brands[0].byEngine[0].figures.mentionRate.value").value(nullValue())) // 24 < 30
                .andExpect(jsonPath("$.brands[0].byEngine[1].key").value("gemini"))
                .andExpect(jsonPath("$.brands[0].byEngine[1].figures.meanPosition").value(nullValue()))
                .andExpect(jsonPath("$.brands[1].byLocale", hasSize(1)))
                .andExpect(jsonPath("$.brands[1].byLocale[0].key").value("de"))
                .andExpect(jsonPath("$.brands[1].byLocale[0].figures.answers").value(40));
    }

    @Test
    void agreesWithTheScoreSummaryShareOfVoice() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        seed(rival);
        mvc.perform(get("/v1/projects/" + project + "/score").header("Authorization", s.token()))
                .andExpect(jsonPath("$.shareOfVoice[0].share.value").value(23.1));
    }

    @Test
    void filtersAndIsolation() throws Exception {
        seed(competitor("Snowboard Heroes", false));
        mvc.perform(get(url()).param("engine", "gemini").header("Authorization", s.token()))
                .andExpect(jsonPath("$.answers").value(16))
                .andExpect(jsonPath("$.brands[0].overall.mentions").value(0))
                .andExpect(jsonPath("$.brands[0].byEngine", hasSize(1)));
        mvc.perform(get(url()).param("locale", "it").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("locale"));
        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token()))
                .andExpect(status().isNotFound());
    }
}
