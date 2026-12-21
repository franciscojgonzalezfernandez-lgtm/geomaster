package com.geomaster.core.artifacts;

import com.geomaster.core.jobs.JobsProperties;
import com.geomaster.core.jobs.WorkSignal;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.geomaster.core.recommendations.RecommendationReadRepository;
import com.geomaster.core.score.ScoreTestSupport;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Artifacts API and worker against Postgres, with a scripted generator (artifacts T7, REQ-11, REQ-14..REQ-20). */
@TestPropertySource(properties = {"geomaster.artifacts.enabled=true", "geomaster.artifacts.worker-enabled=false"})
class ArtifactsApiTest extends ScoreTestSupport {

    @Autowired
    ArtifactRepository artifacts;

    @Autowired
    RecommendationReadRepository recommendations;

    UUID faqRec;

    @BeforeEach
    void seed() {
        UUID scan = scan("completed", true);
        Unit unit = unit(scan, "gemini", 1, "done", "ext-2");
        String text = "{\"source\":\"model\",\"locales\":{\"de\":{\"title\":\"FAQ zu Preisen\",\"whyItMatters\":\"Weil.\","
                + "\"startHere\":\"Heute.\",\"assumptions\":[]}}}";
        String affected = "{\"answers\":12,\"ownNamed\":2,\"windowAnswers\":40,\"cells\":[{\"promptId\":\"" + prompt
                + "\",\"engine\":\"gemini\",\"locale\":\"de\",\"answers\":12,\"ownNamed\":2}]}";
        String evidence = "[{\"unitId\":\"" + unit.id() + "\",\"quote\":\"Snowboard Heroes bietet Kurse an.\",\"source\":\"excerpt\"}]";
        faqRec = db.sql("""
                INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, status,
                    priority, priority_label, impact, effort, confidence, points_low, points_high, affected, evidence,
                    text, first_scan_id, last_scan_id)
                VALUES (:a, :p, 'create_faq:de:topic=pricing', 'create_faq', '{"topic":"pricing"}', 'de', 'open', 5,
                    'p1', 'high', 'medium', 'medium', 1.5, 4.5, CAST(:af AS jsonb), CAST(:ev AS jsonb), CAST(:tx AS jsonb), :s, :s)
                RETURNING id
                """).param("a", s.accountId()).param("p", project).param("af", affected).param("ev", evidence)
                .param("tx", text).param("s", scan).query(UUID.class).single();
        plan("pro");
    }

    @AfterEach
    void clean() {
        db.sql("DELETE FROM artifact WHERE project_id = :p").param("p", project).update();
    }

    void plan(String id) {
        db.sql("UPDATE account SET plan_id = :plan WHERE id = :a").param("plan", id).param("a", s.accountId()).update();
    }

    @Autowired
    WorkSignal signal;

    String recUrl() {
        return "/v1/projects/" + project + "/recommendations/" + faqRec + "/artifacts";
    }

    ResultActions create(String type) throws Exception {
        return mvc.perform(post(recUrl()).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"" + type + "\"}"));
    }

    ArtifactWorker worker(String... outputs) {
        return new ArtifactWorker(artifacts, recommendations, new ArtifactGenerator(new ArtifactGeneratorTest.Scripted(outputs),
                ArtifactGeneratorTest.PROPS, ArtifactGeneratorTest.COSTS), null,
                new WorkSignal(), new JobsProperties(null));
    }

    Map<String, Object> row(UUID id) {
        return db.sql("SELECT status, reason, counted, attempts, input_tokens, cost_chf, next_attempt_at > now() AS later FROM artifact WHERE id = :id")
                .param("id", id).query().singleRow();
    }

    @Test
    void anArtifactIsAcceptedWrittenInTheBackgroundEditedAndRegenerated() throws Exception {
        signal.await(WorkSignal.ARTIFACT, Duration.ZERO); // forget earlier wakes
        UUID id = idOf(create("faq").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("generating"))
                .andExpect(jsonPath("$.locale").value("de"))
                .andExpect(jsonPath("$.version").value(1)));
        assertTrue(signal.await(WorkSignal.ARTIFACT, Duration.ofSeconds(1)), "worker woken (idle-database REQ-4)");
        create("faq").andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("already_generating"));
        mvc.perform(get(recUrl()).header("Authorization", s.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.allowedTypes[0]").value("faq"))
                .andExpect(jsonPath("$.allowedTypes[1]").value("schema"))
                .andExpect(jsonPath("$.remainingThisMonth").value(49));

        assertEquals(1, worker(ArtifactGeneratorTest.faq("e1")).drainOnce());

        String one = "/v1/projects/" + project + "/artifacts/" + id;
        mvc.perform(get(one).header("Authorization", s.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.status").value("ready"))
                .andExpect(jsonPath("$.content.items", hasSize(5)))
                .andExpect(jsonPath("$.sources[0].id").value("e1"))
                .andExpect(jsonPath("$.sources[0].kind").value("answer"))
                .andExpect(jsonPath("$.model").value("claude-sonnet-5-5-20261101"));
        assertEquals(true, row(id).get("counted"));

        mvc.perform(patch(one).header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"editedContent\":{\"items\":[]}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.edited").value(true))
                .andExpect(jsonPath("$.content.items", hasSize(5)));
        mvc.perform(post(one + "/regenerate").header("Authorization", s.token())).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.version").value(2));
        mvc.perform(get(recUrl()).header("Authorization", s.token()))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.remainingThisMonth").value(48));
    }

    @Test
    void refusalsCarryStableCodes() throws Exception {
        create("brief").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.reason").value("type_not_allowed"));
        create("poem").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("type"));
        plan("free");
        create("faq").andExpect(status().isForbidden()).andExpect(jsonPath("$.limit").value("artifacts"));
        plan("pro");
        UUID id = idOf(create("schema").andExpect(status().isAccepted()));
        mvc.perform(patch("/v1/projects/" + project + "/artifacts/" + id).header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"editedContent\":{}}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.reason").value("not_ready"));
    }

    @Test
    void theMonthlyLimitCountsReadyAndGeneratingButNotFailed() throws Exception {
        plan("beta"); // 10 a month
        for (int v = 1; v <= 9; v++) {
            db.sql("""
                    INSERT INTO artifact (account_id, project_id, recommendation_id, type, locale, version, status, content, counted)
                    VALUES (:a, :p, :r, 'faq', 'de', :v, 'ready', '{}', true)
                    """).param("a", s.accountId()).param("p", project).param("r", faqRec).param("v", v).update();
        }
        db.sql("""
                INSERT INTO artifact (account_id, project_id, recommendation_id, type, locale, version, status, reason)
                VALUES (:a, :p, :r, 'schema', 'de', 1, 'failed', 'ungrounded')
                """).param("a", s.accountId()).param("p", project).param("r", faqRec).update();
        create("faq").andExpect(status().isAccepted()).andExpect(jsonPath("$.version").value(10));
        create("schema").andExpect(status().isForbidden()).andExpect(jsonPath("$.limit").value("artifacts"));
    }

    @Test
    void anotherAccountSeesNothing() throws Exception {
        UUID id = idOf(create("faq").andExpect(status().isAccepted()));
        Session other = signIn();
        mvc.perform(get(recUrl()).header("Authorization", other.token())).andExpect(status().isNotFound());
        mvc.perform(post(recUrl()).header("Authorization", other.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"faq\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/v1/projects/" + project + "/artifacts/" + id).header("Authorization", other.token()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/v1/projects/" + project + "/artifacts/" + id + "/regenerate")
                .header("Authorization", other.token())).andExpect(status().isNotFound());
    }

    @Test
    void ungroundedOutputFailsWithoutCountingAndRecordsTheSpend() throws Exception {
        UUID id = idOf(create("faq").andExpect(status().isAccepted()));
        worker(ArtifactGeneratorTest.faq("c9"), ArtifactGeneratorTest.faq("c9")).drainOnce();
        Map<String, Object> r = row(id);
        assertEquals("failed", r.get("status"));
        assertEquals("ungrounded", r.get("reason"));
        assertEquals(false, r.get("counted"));
        assertEquals(10_000, ((Number) r.get("input_tokens")).intValue());
        mvc.perform(get(recUrl()).header("Authorization", s.token())).andExpect(jsonPath("$.remainingThisMonth").value(50));
        create("faq").andExpect(status().isAccepted()).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void providerErrorsRetryLaterThenFail() throws Exception {
        UUID id = idOf(create("faq").andExpect(status().isAccepted()));
        worker("THROW").drainOnce();
        Map<String, Object> r = row(id);
        assertEquals("generating", r.get("status"));
        assertEquals("ProviderException", r.get("reason"));
        assertEquals(true, r.get("later"));
        for (int attempt = 2; attempt <= ArtifactWorker.MAX_ATTEMPTS; attempt++) {
            db.sql("UPDATE artifact SET next_attempt_at = now() WHERE id = :id").param("id", id).update();
            worker("THROW").drainOnce();
        }
        r = row(id);
        assertEquals("failed", r.get("status"));
        assertEquals("provider_error", r.get("reason"));
        assertTrue(ArtifactWorker.backoff(2).toMinutes() == 5);
    }
}
