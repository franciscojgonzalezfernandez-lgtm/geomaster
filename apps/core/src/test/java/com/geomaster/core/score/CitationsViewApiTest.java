package com.geomaster.core.score;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /v1/projects/{id}/citations} over a real Postgres (dashboard T8; REQ-6, REQ-8). */
class CitationsViewApiTest extends ScoreTestSupport {

    String url() {
        return "/v1/projects/" + project + "/citations";
    }

    /**
     * Four answers with data: two OpenAI cite the wiki (one twice on different pages), one also cites
     * the own site; one Gemini cites the rival's site and the wiki; one Claude cites nothing. An answer
     * whose extraction failed cites the wiki too and does not count.
     */
    void seed(UUID rival) {
        UUID scan = scan("completed", true);
        Unit a = unit(scan, "openai", 1, "done", "ext-2");
        Unit b = unit(scan, "openai", 2, "done", "ext-2");
        Unit c = unit(scan, "gemini", 3, "done", "ext-2");
        unit(scan, "claude", 4, "done", "ext-2");
        Unit failed = unit(scan, "openai", 5, "failed", "ext-2");
        citation(scan, a, "https://ride-flumserberg.ch/kurse", "ride-flumserberg.ch", "own", own);
        citation(scan, a, "https://wiki.ch/flumserberg", "wiki.ch", "third_party", null);
        citation(scan, b, "https://wiki.ch/flumserberg", "wiki.ch", "third_party", null);
        citation(scan, b, "https://wiki.ch/snowboard", "wiki.ch", "third_party", null);
        citation(scan, c, "https://heroes.ch/", "heroes.ch", "competitor", rival);
        citation(scan, c, "https://wiki.ch/snowboard", "wiki.ch", "third_party", null);
        citation(scan, failed, "https://wiki.ch/other", "wiki.ch", "third_party", null);
    }

    @Test
    void emptyBeforeTheFirstAnalysedScan() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("no_data"))
                .andExpect(jsonPath("$.domains", hasSize(0)));
    }

    @Test
    void returnsDomainsAndUrlsOrderedByAnswers() throws Exception {
        UUID rival = competitor("Snowboard Heroes", false);
        seed(rival);

        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.answers").value(4))
                .andExpect(jsonPath("$.answersWithCitations").value(3))
                .andExpect(jsonPath("$.domains", hasSize(3)))
                .andExpect(jsonPath("$.domains[0].domain").value("wiki.ch"))
                .andExpect(jsonPath("$.domains[0].domainClass").value("third_party"))
                .andExpect(jsonPath("$.domains[0].answers").value(3))
                .andExpect(jsonPath("$.domains[0].engines", contains("openai", "gemini")))
                .andExpect(jsonPath("$.domains[0].urls", hasSize(2)))
                .andExpect(jsonPath("$.domains[0].urls[0].answers").value(2))
                .andExpect(jsonPath("$.domains[1].domain").value("heroes.ch"))
                .andExpect(jsonPath("$.domains[1].domainClass").value("competitor"))
                .andExpect(jsonPath("$.domains[1].brandId").value(rival.toString()))
                .andExpect(jsonPath("$.domains[2].domain").value("ride-flumserberg.ch"))
                .andExpect(jsonPath("$.domains[2].domainClass").value("own"));
    }

    @Test
    void filtersByEngineAndClass() throws Exception {
        seed(competitor("Snowboard Heroes", false));
        mvc.perform(get(url()).param("engine", "gemini").header("Authorization", s.token()))
                .andExpect(jsonPath("$.answers").value(1))
                .andExpect(jsonPath("$.domains", hasSize(2)));
        mvc.perform(get(url()).param("class", "own").header("Authorization", s.token()))
                .andExpect(jsonPath("$.filters.citationClass").value("own"))
                .andExpect(jsonPath("$.answersWithCitations").value(3))
                .andExpect(jsonPath("$.domains", hasSize(1)))
                .andExpect(jsonPath("$.domains[0].domain").value("ride-flumserberg.ch"));
    }

    @Test
    void rejectsUnknownFiltersAndOtherAccounts() throws Exception {
        mvc.perform(get(url()).param("class", "partner").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("class"));
        Session stranger = signIn();
        mvc.perform(get(url()).header("Authorization", stranger.token()))
                .andExpect(status().isNotFound());
    }
}
