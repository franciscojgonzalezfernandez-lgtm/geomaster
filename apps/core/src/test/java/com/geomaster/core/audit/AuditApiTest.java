package com.geomaster.core.audit;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Read and re-run the web audit through the API (web-audit T5, REQ-6, REQ-10). */
class AuditApiTest extends ApiTestSupport {

    private UUID project(Session s) throws Exception {
        return idOf(createProject(s, "{\"domain\":\"audit-api-" + UUID.randomUUID().toString().substring(0, 8)
                + ".ch\",\"languages\":[\"de\"],\"country\":\"CH\"}"));
    }

    @Test
    void emptyBeforeTheFirstAuditThenQueuedOnRequest() throws Exception {
        Session s = signIn();
        UUID p = project(s);
        mvc.perform(get("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latest").value(nullValue()))
                .andExpect(jsonPath("$.run").value(nullValue()));

        mvc.perform(post("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.run.status").value("queued"));

        mvc.perform(post("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("already_active"));
    }

    @Test
    void showsTheLatestDoneAuditWithItsChecksAndThrottlesReruns() throws Exception {
        Session s = signIn();
        UUID p = project(s);
        db.sql("""
                INSERT INTO web_audit (account_id, project_id, trigger, status, version, score, checks, finished_at)
                VALUES (:a, :p, 'schedule', 'done', 'audit-1', 72.5, CAST(:c AS jsonb), now())
                """).param("a", s.accountId()).param("p", p)
                .param("c", "[{\"id\":\"ai_bots\",\"weight\":25,\"outcome\":\"partial\",\"fraction\":0.5,\"evidence\":{\"blocked\":[\"GPTBot\"]}}]")
                .update();

        mvc.perform(get("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latest.score").value(72.5))
                .andExpect(jsonPath("$.latest.version").value("audit-1"))
                .andExpect(jsonPath("$.latest.checks[0].id").value("ai_bots"))
                .andExpect(jsonPath("$.latest.checks[0].outcome").value("partial"))
                .andExpect(jsonPath("$.latest.checks[0].evidence.blocked[0]").value("GPTBot"))
                .andExpect(jsonPath("$.run.status").value("done"));

        mvc.perform(post("/v1/projects/" + p + "/audit").header("Authorization", s.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.reason").value("too_soon"));
    }

    @Test
    void anotherAccountsProjectIsNotFound() throws Exception {
        UUID p = project(signIn());
        Session other = signIn();
        mvc.perform(get("/v1/projects/" + p + "/audit").header("Authorization", other.token()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/v1/projects/" + p + "/audit").header("Authorization", other.token()))
                .andExpect(status().isNotFound());
    }
}
