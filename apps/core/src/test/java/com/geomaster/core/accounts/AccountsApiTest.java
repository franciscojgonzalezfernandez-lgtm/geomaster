package com.geomaster.core.accounts;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end accounts/projects API over a real Postgres (Testcontainers). */
class AccountsApiTest extends ApiTestSupport {

    @Test
    void firstSignInProvisionsOneFreeAccountAndReturningUserReusesIt() throws Exception {
        UUID user = newUser();
        Session provisioning = new Session(user, null, null);

        mvc.perform(post("/v1/users/me").header("Authorization", provisioning.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.planId").value("free"))
                .andExpect(jsonPath("$.user.interfaceLocale").value("en"));
        mvc.perform(post("/v1/users/me").header("Authorization", provisioning.token()))
                .andExpect(status().isOk());

        int accounts = db.sql("SELECT count(*) FROM account_member WHERE user_id = :u AND role = 'owner'")
                .param("u", user).query(Integer.class).single();
        assertEquals(1, accounts, "returning user must not get a second account (REQ-3)");
    }

    @Test
    void grantedEmailGetsItsPlanAtSignUpAndAgainAtNextSignIn() throws Exception {
        UUID user = db.sql("INSERT INTO app_user (email, name) VALUES (:email, 'Owner') RETURNING id")
                .param("email", GRANTED_EMAIL.toLowerCase())
                .query(UUID.class).single();
        Session provisioning = new Session(user, null, null);

        mvc.perform(post("/v1/users/me").header("Authorization", provisioning.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.planId").value("premium"));

        // An account created before the grant (here: reset by hand) moves at the next sign-in.
        db.sql("UPDATE account SET plan_id = 'free' WHERE id IN "
                        + "(SELECT account_id FROM account_member WHERE user_id = :u)")
                .param("u", user).update();
        mvc.perform(post("/v1/users/me").header("Authorization", provisioning.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.planId").value("premium"));
    }

    @Test
    void accountLessTokenCannotReadBusinessData() throws Exception {
        Session provisioning = new Session(newUser(), null, null);
        mvc.perform(get("/v1/projects").header("Authorization", provisioning.token()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void missingOrInvalidTokenIs401() throws Exception {
        mvc.perform(get("/v1/projects")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/account").header("Authorization", "Bearer nope")).andExpect(status().isUnauthorized());
    }

    @Test
    void interfaceLocaleIsPersisted() throws Exception {
        Session s = signIn();
        mvc.perform(patch("/v1/users/me").header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"interfaceLocale\":\"de\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interfaceLocale").value("de"));
        mvc.perform(patch("/v1/users/me").header("Authorization", s.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"interfaceLocale\":\"it\"}"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void getAccountReturnsCurrentAccountAndRejectsForeignAccountClaim() throws Exception {
        Session s = signIn();
        Session other = signIn();
        mvc.perform(get("/v1/account").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(s.accountId().toString()));
        // A token claiming an account the user is not a member of sees nothing.
        mvc.perform(get("/v1/account").header("Authorization", s.token(other.accountId(), "free")))
                .andExpect(status().isNotFound());
    }

    @Test
    void createNormalisesDomainAndIsIdempotent() throws Exception {
        Session s = signIn();
        String id = createProject(s, "{\"domain\":\"https://www.RideFlumserberg.ch/\",\"languages\":[\"de\"],\"country\":\"ch\",\"region\":\"SG\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.domain").value("rideflumserberg.ch"))
                .andExpect(jsonPath("$.country").value("CH"))
                .andExpect(jsonPath("$.languages[0]").value("de"))
                .andReturn().getResponse().getContentAsString().replaceAll(".*\"id\":\"([0-9a-f-]+)\".*", "$1");

        createProject(s, "{\"domain\":\"rideflumserberg.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        mvc.perform(get("/v1/projects").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void invalidInputIs422NamingTheField() throws Exception {
        Session s = signIn();
        createProject(s, "{\"domain\":\"not a domain\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("domain"));
        createProject(s, "{\"domain\":\"a.ch\",\"languages\":[],\"country\":\"CH\"}")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("languages"));
        createProject(s, "{\"domain\":\"a.ch\",\"languages\":[\"it\"],\"country\":\"CH\"}")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("languages"));
        createProject(s, "{\"domain\":\"a.ch\",\"languages\":[\"de\"],\"country\":\"Switzerland\"}")
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("country"));
    }

    @Test
    void planLimitsComeFromPlansJson() throws Exception {
        Session s = signIn();
        int maxLanguages = plans.get("free").languages();
        int maxDomains = plans.get("free").domains();

        List<String> tooMany = List.of("en", "de", "fr", "es").subList(0, Math.min(4, maxLanguages + 1));
        if (tooMany.size() > maxLanguages) {
            createProject(s, "{\"domain\":\"langs.ch\",\"languages\":" + json(tooMany) + ",\"country\":\"CH\"}")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.limit").value("languages"))
                    .andExpect(jsonPath("$.allowed").value(maxLanguages));
        }

        for (int i = 0; i < maxDomains; i++) {
            createProject(s, "{\"domain\":\"site" + i + ".ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                    .andExpect(status().isCreated());
        }
        createProject(s, "{\"domain\":\"one-too-many.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.limit").value("domains"))
                .andExpect(jsonPath("$.allowed").value(maxDomains));
        // Re-creating an existing domain is idempotent, not a limit breach (REQ-10).
        createProject(s, "{\"domain\":\"site0.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isOk());
    }

    @Test
    void anotherAccountsProjectIs404() throws Exception {
        Session owner = signIn();
        Session other = signIn();
        String id = createProject(owner, "{\"domain\":\"owner.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().replaceAll(".*\"id\":\"([0-9a-f-]+)\".*", "$1");

        mvc.perform(get("/v1/projects/" + id).header("Authorization", owner.token())).andExpect(status().isOk());
        mvc.perform(get("/v1/projects/" + id).header("Authorization", other.token())).andExpect(status().isNotFound());
        mvc.perform(get("/v1/projects").header("Authorization", other.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void projectReadsRequireMembershipOfTheTokensAccount() throws Exception {
        Session owner = signIn();
        Session intruder = signIn();
        createProject(owner, "{\"domain\":\"members-only.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated());
        mvc.perform(get("/v1/projects").header("Authorization", intruder.token(owner.accountId(), "free")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerDeletesAccountAndEveryTenantRowGoes() throws Exception {
        Session s = signIn();
        String id = createProject(s, "{\"domain\":\"delete-me.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString().replaceAll(".*\"id\":\"([0-9a-f-]+)\".*", "$1");

        mvc.perform(delete("/v1/account").header("Authorization", s.token())).andExpect(status().isNoContent());

        // Every table with an account_id column (now and in future migrations) must be empty for it.
        List<String> tables = db.sql("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = 'public' AND column_name = 'account_id'
                """).query(String.class).list();
        for (String table : tables) {
            int left = db.sql("SELECT count(*) FROM " + table + " WHERE account_id = :a")
                    .param("a", s.accountId()).query(Integer.class).single();
            assertEquals(0, left, table + " still holds rows for the deleted account (REQ-18)");
        }
        int languages = db.sql("SELECT count(*) FROM project_language WHERE project_id = :p")
                .param("p", UUID.fromString(id)).query(Integer.class).single();
        assertEquals(0, languages);
        mvc.perform(get("/v1/account").header("Authorization", s.token())).andExpect(status().isNotFound());
    }

    @Test
    void deletingTheAccountDeletesItsUserUnlessTheyHaveAnotherAccount() throws Exception {
        Session s = signIn();
        String email = email(s.userId());
        db.sql("INSERT INTO auth_session (user_id, token, expires_at) VALUES (:u, :t, now())")
                .param("u", s.userId()).param("t", "t-" + s.userId()).update();
        db.sql("INSERT INTO auth_identity (user_id, provider_id, provider_account_id) VALUES (:u, 'google', :t)")
                .param("u", s.userId()).param("t", "g-" + s.userId()).update();
        db.sql("INSERT INTO auth_verification (identifier, value, expires_at) VALUES ('link', :v, now()), ('link', :other, now())")
                .param("v", "{\"email\":\"" + email + "\"}").param("other", "{\"email\":\"x" + email + "\"}").update();

        mvc.perform(delete("/v1/account").header("Authorization", s.token())).andExpect(status().isNoContent());

        assertEquals(0, count("app_user WHERE id = :u", s.userId()));
        assertEquals(0, count("auth_session WHERE user_id = :u", s.userId()));
        assertEquals(0, count("auth_identity WHERE user_id = :u", s.userId()));
        assertEquals(List.of("{\"email\":\"x" + email + "\"}"), db.sql("SELECT value FROM auth_verification WHERE strpos(value, :e) > 0")
                .param("e", email).query(String.class).list(), "only this user's sign-in links go");

        Session both = signIn();
        Session other = signIn();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", other.accountId()).param("u", both.userId()).update();
        mvc.perform(delete("/v1/account").header("Authorization", both.token())).andExpect(status().isNoContent());
        assertEquals(1, count("app_user WHERE id = :u", both.userId()));
    }

    private int count(String fromWhere, UUID user) {
        return db.sql("SELECT count(*) FROM " + fromWhere).param("u", user).query(Integer.class).single();
    }

    private String email(UUID user) {
        return db.sql("SELECT email::text FROM app_user WHERE id = :u").param("u", user).query(String.class).single();
    }

    @Test
    void ownerExportsOnlyTheirOwnData() throws Exception {
        Session s = signIn();
        Session other = signIn();
        createProject(s, "{\"domain\":\"export-me.ch\",\"languages\":[\"de\"],\"country\":\"CH\",\"region\":\"Z\u00fcrich \\\"City\\\"\"}").andExpect(status().isCreated());
        createProject(other, "{\"domain\":\"not-yours.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}").andExpect(status().isCreated());
        db.sql("INSERT INTO auth_session (user_id, token, expires_at) VALUES (:u, :t, now())")
                .param("u", s.userId()).param("t", "secret-" + s.userId()).update();

        String body = mvc.perform(get("/v1/account/export").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(email(s.userId())))
                .andExpect(jsonPath("$.account.your_role").value("owner"))
                .andExpect(jsonPath("$.subscription").value(nullValue()))
                .andExpect(jsonPath("$.projects", hasSize(1)))
                .andExpect(jsonPath("$.projects[0].domain").value("export-me.ch"))
                .andExpect(jsonPath("$.projects[0].region").value("Z\u00fcrich \"City\""))
                .andExpect(jsonPath("$.projects[0].languages[0]").value("de"))
                .andExpect(jsonPath("$.brands[0].kind").value("own"))
                .andExpect(jsonPath("$.sign_in_sessions", hasSize(1)))
                .andExpect(jsonPath("$.answers", hasSize(0)))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertFalse(body.contains("secret-") || body.contains("not-yours") || body.contains(other.accountId().toString()));

        UUID member = newUser();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", s.accountId()).param("u", member).update();
        mvc.perform(get("/v1/account/export").header("Authorization", new Session(member, s.accountId(), "free").token()))
                .andExpect(status().isForbidden());
    }

    /** A new tenant table must be exported or added here with a reason (REQ-20). */
    @Test
    void everyTenantTableIsExportedOrLeftOutOnPurpose() {
        Set<String> leftOut = Set.of(
                "recommendation_run", "prompt_pack_run", "stripe_event",                        // job state
                "onboarding_llm_call", "recommendation_llm_call", "rag_embedding_call",         // our own costs
                "rag_chunk");                                                                   // derived from indexed_pages
        String sql = Arrays.stream(AccountExport.SECTIONS).map(AccountExport.Section::sql).collect(Collectors.joining("\n"));
        List<String> missing = db.sql("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = 'public' AND column_name = 'account_id'
                """).query(String.class).list().stream()
                .filter(t -> !leftOut.contains(t) && !sql.matches("(?s).*(FROM|JOIN) " + t + "\\b.*"))
                .toList();
        assertEquals(List.of(), missing, "tables missing from AccountExport");
    }

    @Test
    void onlyAnOwnerCanDeleteTheAccount() throws Exception {
        Session owner = signIn();
        UUID member = newUser();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", owner.accountId()).param("u", member).update();
        Session asMember = new Session(member, owner.accountId(), "free");

        mvc.perform(delete("/v1/account").header("Authorization", asMember.token())).andExpect(status().isForbidden());
        mvc.perform(get("/v1/account").header("Authorization", owner.token())).andExpect(status().isOk());
    }

    private static String json(List<String> values) {
        List<String> quoted = new ArrayList<>();
        values.forEach(v -> quoted.add("\"" + v + "\""));
        return "[" + String.join(",", quoted) + "]";
    }
}
