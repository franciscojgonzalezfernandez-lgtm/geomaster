package com.geomaster.core.recommendations;

import com.geomaster.core.score.ScoreTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** List with plan cap, detail, status transitions and account isolation (recommendations T5; REQ-17, REQ-20, REQ-21). */
class RecommendationsApiTest extends ScoreTestSupport {

    UUID scan;
    Unit unit;

    String url() {
        return "/v1/projects/" + project + "/recommendations";
    }

    void plan(String id) {
        db.sql("UPDATE account SET plan_id = :p WHERE id = :a").param("p", id).param("a", s.accountId()).update();
    }

    void seedScan() {
        scan = scan("completed", true);
        unit = unit(scan, "gemini", 1, "done", "ext-2");
        citation(scan, unit, "https://guide.ch/a", "guide.ch", "third_party", null);
        db.sql("INSERT INTO recommendation_run (account_id, project_id, scan_id, status) VALUES (:a, :p, :s, 'done')")
                .param("a", s.accountId()).param("p", project).param("s", scan).update();
    }

    /** A recommendation with model text in German, or template text when {@code title} is null. */
    UUID rec(String key, String type, double priority, String status, String title) {
        String text = title == null ? "{\"source\":\"template\",\"locales\":{}}"
                : "{\"source\":\"model\",\"locales\":{\"de\":{\"title\":\"" + title
                + "\",\"whyItMatters\":\"Weil.\",\"startHere\":\"Heute.\",\"assumptions\":[\"A1\"]}}}";
        String affected = "{\"answers\":12,\"ownNamed\":2,\"windowAnswers\":40,\"cells\":[{\"promptId\":\"" + prompt
                + "\",\"engine\":\"gemini\",\"locale\":\"de\",\"answers\":12,\"ownNamed\":2}]}";
        String evidence = "[{\"unitId\":\"" + unit.id() + "\",\"quote\":\"answer\",\"source\":\"excerpt\"}]";
        return db.sql("""
                INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, status,
                    priority, priority_label, impact, effort, confidence, points_low, points_high, affected, evidence,
                    text, first_scan_id, last_scan_id, done_at)
                VALUES (:a, :p, :k, :t, '{"topic":"how_to"}', 'de', :st, :pr, 'p1', 'high', 'medium', 'medium', 1.5, 4.5,
                    CAST(:af AS jsonb), CAST(:ev AS jsonb), CAST(:tx AS jsonb), :s, :s,
                    CASE WHEN :st IN ('done', 'verified', 'no_impact') THEN now() END)
                RETURNING id
                """).param("a", s.accountId()).param("p", project).param("k", key).param("t", type).param("st", status)
                .param("pr", priority).param("af", affected).param("ev", evidence).param("tx", text).param("s", scan)
                .query(UUID.class).single();
    }

    @Test
    void noDataBeforeAnyAnalysedScan() throws Exception {
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("no_data"))
                .andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void freeSeesItsThreeBestOpenOnesAndHowManyAreHidden() throws Exception {
        plan("free");
        seedScan();
        for (int i = 1; i <= 5; i++) {
            rec("create_faq:de:k" + i, "create_faq", 10 - i, "open", null);
        }
        rec("quote_block:de:x", "quote_block", 20, "dismissed", null);
        mvc.perform(get(url()).header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ready"))
                .andExpect(jsonPath("$.generatedForScanId").value(scan.toString()))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].key").value("create_faq:de:k1"))
                .andExpect(jsonPath("$.items[0].engines[0]").value("gemini"))
                .andExpect(jsonPath("$.items[0].textSource").value("template"))
                .andExpect(jsonPath("$.items[0].title").value(nullValue()))
                .andExpect(jsonPath("$.hiddenByPlan").value(2))
                .andExpect(jsonPath("$.visibleLimit").value(3))
                .andExpect(jsonPath("$.verification").value(false));
        mvc.perform(get(url()).param("status", "dismissed").header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void filtersAndTextInTheRequestedLanguage() throws Exception {
        plan("pro");
        seedScan();
        rec("create_faq:de:a", "create_faq", 5, "open", "FAQ schreiben");
        rec("quote_block:de:b", "quote_block", 4, "in_progress", null);
        mvc.perform(get(url()).param("type", "create_faq").header("Authorization", s.token())
                        .header("Accept-Language", "de-CH,de;q=0.9"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].title").value("FAQ schreiben"))
                .andExpect(jsonPath("$.items[0].textLocale").value("de"))
                .andExpect(jsonPath("$.hiddenByPlan").value(0))
                .andExpect(jsonPath("$.verification").value(true));
        // No French text yet: the stored German is served and says so (REQ-9 until T9).
        mvc.perform(get(url()).param("status", "open").header("Authorization", s.token()).header("Accept-Language", "fr"))
                .andExpect(jsonPath("$.items[0].textLocale").value("de"));
        mvc.perform(get(url()).param("engine", "openai").header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get(url()).param("engine", "bing").header("Authorization", s.token()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void detailCarriesEvidenceAffectedPromptsAndCitedDomains() throws Exception {
        plan("pro");
        seedScan();
        UUID id = rec("create_faq:de:a", "create_faq", 5, "open", "FAQ schreiben");
        mvc.perform(get(url() + "/" + id).header("Authorization", s.token()).header("Accept-Language", "de"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.id").value(id.toString()))
                .andExpect(jsonPath("$.summary.pointsHigh").value(4.5))
                .andExpect(jsonPath("$.whyItMatters").value("Weil."))
                .andExpect(jsonPath("$.assumptions[0]").value("A1"))
                .andExpect(jsonPath("$.evidence[0].quote").value("answer"))
                .andExpect(jsonPath("$.evidence[0].engine").value("gemini"))
                .andExpect(jsonPath("$.evidence[0].promptText").value("Preise?"))
                .andExpect(jsonPath("$.affectedPrompts[0].text").value("Preise?"))
                .andExpect(jsonPath("$.affectedPrompts[0].answers").value(12))
                .andExpect(jsonPath("$.citedDomains[0]").value("guide.ch"));
    }

    String body(String status) {
        return "{\"status\":\"" + status + "\"}";
    }

    @Test
    void statusMovesAlongTheLifecycle() throws Exception {
        plan("pro");
        seedScan();
        UUID id = rec("create_faq:de:a", "create_faq", 5, "open", null);
        String one = url() + "/" + id;
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("in_progress")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.status").value("in_progress"));
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("done")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.status").value("done"));
        assertEquals(true, db.sql("SELECT done_at IS NOT NULL FROM recommendation WHERE id = :id").param("id", id).query(Boolean.class).single());
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("open")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("invalid_transition"));
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("dismissed")))
                .andExpect(status().isOk());
        assertEquals(true, db.sql("SELECT done_at IS NULL FROM recommendation WHERE id = :id").param("id", id).query(Boolean.class).single());
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("open")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.statusChangedAt", notNullValue()));
        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("verified")))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void freeCannotMarkDone() throws Exception {
        plan("free");
        seedScan();
        UUID id = rec("create_faq:de:a", "create_faq", 5, "open", null);
        mvc.perform(patch(url() + "/" + id).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(body("done")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.limit").value("verification"));
        assertEquals("open", db.sql("SELECT status FROM recommendation WHERE id = :id").param("id", id).query(String.class).single());
    }

    @Test
    void anotherAccountSeesNothing() throws Exception {
        plan("pro");
        seedScan();
        UUID id = rec("create_faq:de:a", "create_faq", 5, "open", null);
        Session other = signIn();
        mvc.perform(get(url()).header("Authorization", other.token())).andExpect(status().isNotFound());
        mvc.perform(get(url() + "/" + id).header("Authorization", other.token())).andExpect(status().isNotFound());
        mvc.perform(patch(url() + "/" + id).header("Authorization", other.token()).contentType(MediaType.APPLICATION_JSON)
                .content(body("dismissed"))).andExpect(status().isNotFound());
    }
}
