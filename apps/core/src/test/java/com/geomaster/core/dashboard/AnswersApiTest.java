package com.geomaster.core.dashboard;

import com.geomaster.core.score.ScoreTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/answers} over a real Postgres (dashboard T1; REQ-1..REQ-3, REQ-8). */
class AnswersApiTest extends ScoreTestSupport {

    String url() {
        return "/v1/projects/" + project + "/answers";
    }

    UUID callOf(Unit u) {
        return db.sql("SELECT llm_call_id FROM scan_unit WHERE id = :u").param("u", u.id()).query(UUID.class).single();
    }

    void searched(Unit u, int searches, String html) {
        db.sql("UPDATE llm_call SET search_count = :n, search_suggestions_html = :h WHERE id = :c")
                .param("n", searches).param("h", html).param("c", callOf(u)).update();
    }

    String body(String query) throws Exception {
        return mvc.perform(get(url() + query).header("Authorization", s.token()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void emptyBeforeTheFirstAnalysedScan() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void listsTheWindowNewestScanFirstWithMentionsAndCitations() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        UUID older = scan("completed", true);
        unit(older, "openai", 1, "done", "ext-2");
        UUID newer = scan("completed", true);
        Unit u = unit(newer, "openai", 1, "done", "ext-2");
        mention(newer, u, 1, rival, 1);
        mention(newer, u, 2, own, 2);
        citation(newer, u, "https://ride-flumserberg.ch/kurse", "own", own);
        unit(newer, "claude", 1, null, "ext-2");                       // extraction not started yet

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].scanId").value(newer.toString()))
                .andExpect(jsonPath("$.items[2].scanId").value(older.toString()))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());

        mvc.perform(get(url() + "/" + u.id()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promptId").value(prompt.toString()))
                .andExpect(jsonPath("$.promptText").value("Preise?"))
                .andExpect(jsonPath("$.topic").value("pricing"))
                .andExpect(jsonPath("$.engine").value("openai"))
                .andExpect(jsonPath("$.modelVersion").value("m-2026"))
                .andExpect(jsonPath("$.answerText").value("answer"))
                .andExpect(jsonPath("$.extraction").value("done"))
                .andExpect(jsonPath("$.mentions", hasSize(2)))
                .andExpect(jsonPath("$.mentions[0].name").value("Snowboard Heroes"))
                .andExpect(jsonPath("$.mentions[0].kind").value("competitor"))
                .andExpect(jsonPath("$.mentions[0].evidence").value("n"))
                .andExpect(jsonPath("$.mentions[1].kind").value("own"))
                .andExpect(jsonPath("$.citations", hasSize(1)))
                .andExpect(jsonPath("$.citations[0].kind").value("own"))
                .andExpect(jsonPath("$.citations[0].domain").value("d.ch"))
                .andExpect(jsonPath("$.searchSuggestionsHtml").doesNotExist())
                .andExpect(jsonPath("$.searchSuggestionsMissing").value(false));

        mvc.perform(get(url()).param("engine", "claude").header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].extraction").value("pending"));
    }

    @Test
    void geminiAnswersCarryTheirSearchSuggestionsOrAreFlagged() throws Exception {
        UUID scan = scan("completed", true);
        Unit withHtml = unit(scan, "gemini", 1, "done", "ext-2");
        searched(withHtml, 2, "<div class=\"chips\">snowboard kurs</div>");
        Unit missing = unit(scan, "gemini", 2, "done", "ext-2");
        searched(missing, 1, null);
        Unit openai = unit(scan, "openai", 1, "done", "ext-2");
        searched(openai, 1, "<div>never shown</div>");

        mvc.perform(get(url() + "/" + withHtml.id()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.searchSuggestionsHtml").value("<div class=\"chips\">snowboard kurs</div>"))
                .andExpect(jsonPath("$.searchSuggestionsMissing").value(false));
        mvc.perform(get(url() + "/" + missing.id()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.searchSuggestionsHtml").doesNotExist())
                .andExpect(jsonPath("$.searchSuggestionsMissing").value(true));
        mvc.perform(get(url() + "/" + openai.id()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.searchSuggestionsHtml").doesNotExist())
                .andExpect(jsonPath("$.searchSuggestionsMissing").value(false));
    }

    @Test
    void cursorPagesThroughEveryAnswerOnce() throws Exception {
        UUID first = scan("completed", true);
        UUID second = scan("completed", true);
        for (int i = 1; i <= 3; i++) {
            unit(first, "openai", i, "done", "ext-2");
            unit(second, "openai", i, "done", "ext-2");
        }
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            String json = body("?limit=4" + (cursor == null ? "" : "&cursor=" + cursor));
            seen.addAll(JsonPath.read(json, "$.items[*].unitId"));
            cursor = JsonPath.read(json, "$.nextCursor");
            pages++;
        } while (cursor != null);
        assertThat(pages).isEqualTo(2);
        assertThat(seen).hasSize(6).doesNotHaveDuplicates();
    }

    @Test
    void filtersByMentionBrandAndScan() throws Exception {
        UUID rival = competitor("Rival", false);
        UUID old = scan("completed", true);
        unit(old, "openai", 1, "done", "ext-2");
        for (int i = 2; i <= 5; i++) {                                   // a 5-scan history: old leaves the window
            scan("completed", true);
        }
        UUID latest = scan("completed", true);
        Unit hit = unit(latest, "openai", 1, "done", "ext-2");
        mention(latest, hit, 1, own, 1);
        Unit miss = unit(latest, "openai", 2, "done", "ext-2");
        mention(latest, miss, 1, rival, 1);

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(get(url()).param("mentioned", "true").header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].unitId").value(hit.id().toString()));
        mvc.perform(get(url()).param("mentioned", "false").header("Authorization", s.token()))
                .andExpect(jsonPath("$.items[0].unitId").value(miss.id().toString()));
        mvc.perform(get(url()).param("brandId", rival.toString()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].unitId").value(miss.id().toString()));
        mvc.perform(get(url()).param("scanId", old.toString()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].scanId").value(old.toString()));
    }

    @Test
    void rejectsBadInputAndOtherAccounts() throws Exception {
        UUID scan = scan("completed", true);
        Unit u = unit(scan, "openai", 1, "done", "ext-2");
        mvc.perform(get(url()).param("engine", "perplexity").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("engine"));
        mvc.perform(get(url()).param("limit", "101").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("limit"));
        mvc.perform(get(url()).param("cursor", "not-a-cursor").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("cursor"));
        mvc.perform(get(url()).param("scanId", UUID.randomUUID().toString()).header("Authorization", s.token()))
                .andExpect(status().isNotFound());
        mvc.perform(get(url() + "/" + UUID.randomUUID()).header("Authorization", s.token()))
                .andExpect(status().isNotFound());

        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token())).andExpect(status().isNotFound());
        mvc.perform(get(url() + "/" + u.id()).header("Authorization", stranger.token())).andExpect(status().isNotFound());
    }
}
