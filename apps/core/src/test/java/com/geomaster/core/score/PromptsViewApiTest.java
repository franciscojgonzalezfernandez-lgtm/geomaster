package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/score/prompts} over a real Postgres (dashboard T4; REQ-4, REQ-7, REQ-8). */
class PromptsViewApiTest extends ScoreTestSupport {

    String url() {
        return "/v1/projects/" + project + "/score/prompts";
    }

    /**
     * One analysed scan. Pricing prompt: 40 answers, 30 OpenAI (10 name the brand first, 8 of them
     * positive; the other 20 name the rival first) and 10 Gemini (an untracked school first, no own
     * mention). How-to prompt: 4 OpenAI answers, 1 names the brand.
     */
    UUID seed(UUID rival) {
        UUID howTo = db.sql("INSERT INTO prompt (account_id, project_id, locale, topic) VALUES (:a, :p, 'de', 'how_to') RETURNING id")
                .param("a", s.accountId()).param("p", project).query(UUID.class).single();
        db.sql("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES (:pr, 1, :a, 'Wie lerne ich?')")
                .param("pr", howTo).param("a", s.accountId()).update();
        UUID scan = scan("completed", true);
        for (int i = 1; i <= 40; i++) {
            boolean openai = i <= 30;
            Unit u = unit(scan, openai ? "openai" : "gemini", i, "done", "ext-2");
            if (openai && i <= 10) {
                mention(scan, u, 1, own, 1, i <= 8 ? "positive" : "negative");
                mention(scan, u, 2, rival, 2);
            } else if (openai) {
                mention(scan, u, 1, rival, 1);
            } else {
                mention(scan, u, 1, null, 1);
            }
        }
        for (int i = 1; i <= 4; i++) {
            Unit u = unit(scan, "openai", 100 + i, "done", "ext-2");
            db.sql("UPDATE scan_unit SET prompt_id = :p WHERE id = :u").param("p", howTo).param("u", u.id()).update();
            if (i == 1) {
                mention(scan, u, 1, own, 2);
            }
        }
        return scan;
    }

    @Test
    void emptyBeforeTheFirstAnalysedScan() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("no_data"))
                .andExpect(jsonPath("$.topics", hasSize(0)))
                .andExpect(jsonPath("$.prompts", hasSize(0)));
    }

    @Test
    void returnsTopicsAndPromptsPerEngine() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        UUID scan = seed(rival);

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.windowEndScanId").value(scan.toString()))
                .andExpect(jsonPath("$.minAnswers").value(30))
                .andExpect(jsonPath("$.topics", hasSize(2)))
                .andExpect(jsonPath("$.topics[0].topic").value("pricing"))
                .andExpect(jsonPath("$.topics[0].answers").value(40))
                .andExpect(jsonPath("$.topics[0].presence.value").value(25.0))      // 10 of 40
                .andExpect(jsonPath("$.topics[0].presence.sufficient").value(true))
                .andExpect(jsonPath("$.topics[0].sentiment.positive").value(8))
                .andExpect(jsonPath("$.topics[0].sentiment.negative").value(2))
                .andExpect(jsonPath("$.topics[0].sentiment.neutral").value(0))
                .andExpect(jsonPath("$.topics[1].topic").value("how_to"))
                .andExpect(jsonPath("$.topics[1].presence.value").value(nullValue()))  // 4 < 30 (REQ-7)
                .andExpect(jsonPath("$.topics[1].presence.n").value(4))
                .andExpect(jsonPath("$.prompts", hasSize(2)))
                .andExpect(jsonPath("$.prompts[0].text").value("Preise?"))
                .andExpect(jsonPath("$.prompts[0].locale").value("de"))
                .andExpect(jsonPath("$.prompts[0].engines", hasSize(2)))
                .andExpect(jsonPath("$.prompts[0].engines[0].engine").value("openai"))
                .andExpect(jsonPath("$.prompts[0].engines[0].answers").value(30))
                .andExpect(jsonPath("$.prompts[0].engines[0].hits").value(10))
                .andExpect(jsonPath("$.prompts[0].engines[0].topBrand.brandId").value(rival.toString()))
                .andExpect(jsonPath("$.prompts[0].engines[0].topBrand.name").value("Snowboard Heroes"))
                .andExpect(jsonPath("$.prompts[0].engines[0].topBrand.kind").value("competitor"))
                .andExpect(jsonPath("$.prompts[0].engines[1].engine").value("gemini"))
                .andExpect(jsonPath("$.prompts[0].engines[1].hits").value(0))
                .andExpect(jsonPath("$.prompts[0].engines[1].topBrand.brandId").value(nullValue()))
                .andExpect(jsonPath("$.prompts[0].engines[1].topBrand.kind").value("untracked"))
                .andExpect(jsonPath("$.prompts[1].text").value("Wie lerne ich?"))
                .andExpect(jsonPath("$.prompts[1].engines[0].topBrand.kind").value("own"));
    }

    @Test
    void filtersByEngineAndTopic() throws Exception {
        seed(competitor("Snowboard Heroes", false));

        mvc.perform(get(url()).param("engine", "gemini").header("Authorization", s.token()))
                .andExpect(jsonPath("$.filters.engine").value("gemini"))
                .andExpect(jsonPath("$.topics", hasSize(1)))
                .andExpect(jsonPath("$.topics[0].answers").value(10))
                .andExpect(jsonPath("$.prompts", hasSize(1)))
                .andExpect(jsonPath("$.prompts[0].engines", hasSize(1)));
        mvc.perform(get(url()).param("topic", "how_to").header("Authorization", s.token()))
                .andExpect(jsonPath("$.topics", hasSize(1)))
                .andExpect(jsonPath("$.prompts[0].text").value("Wie lerne ich?"));
    }

    @Test
    void rejectsUnknownFiltersAndOtherAccounts() throws Exception {
        mvc.perform(get(url()).param("topic", "weather").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("topic"));
        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token()))
                .andExpect(status().isNotFound());
    }

    /** scan-engine REQ-26, REQ-27: a key run adds to its prompts, not to their topic. */
    @Test
    void keyRunsCountPerPromptOnly() throws Exception {
        UUID before = scan("completed", true);
        mention(before, unit(before, "openai", 1, "done", "ext-2"), 1, own, 1);
        db.sql("UPDATE scan SET scope = 'key' WHERE id = :s").param("s", before).update();
        seed(competitor("Snowboard Heroes", false));
        UUID key = scan("completed", true);
        mention(key, unit(key, "openai", 1, "done", "ext-2"), 1, own, 1);
        db.sql("UPDATE scan SET scope = 'key' WHERE id = :s").param("s", key).update();

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.topics[0].answers").value(40))
                .andExpect(jsonPath("$.prompts[0].engines[0].answers").value(31))   // the run before the window is out
                .andExpect(jsonPath("$.prompts[0].engines[0].hits").value(11));
        String answers = "/v1/projects/" + project + "/answers";
        mvc.perform(get(answers).param("promptId", prompt.toString()).param("engine", "openai").param("limit", "50")
                        .header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(31)));
        mvc.perform(get(answers).param("topic", "pricing").param("engine", "openai").param("limit", "50")
                        .header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(30)));
    }
}
