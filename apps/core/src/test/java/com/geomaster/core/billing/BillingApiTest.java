package com.geomaster.core.billing;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Billing sync over a real Postgres (specs/billing T5, REQ-14..18, REQ-22). */
class BillingApiTest extends ApiTestSupport {

    private static final Instant T0 = Instant.parse("2027-01-10T10:00:00Z");

    /** Stripe ids are unique per account, so they are derived from the session's account. */
    private static String snapshot(Session s, String event, Instant created, String sub, String status, String plan) {
        return """
                {"eventId":"%s","eventType":"customer.subscription.updated","eventCreated":"%s",
                 "customerId":"cus_%s","subscriptionId":"%s","status":"%s","planId":"%s",
                 "billingInterval":"month","currency":"chf","currentPeriodEnd":"2027-02-10T10:00:00Z",
                 "cancelAtPeriodEnd":false}
                """.formatted(event, created, tag(s), sub + "_" + tag(s), status, plan);
    }

    private static String tag(Session s) {
        return s.accountId().toString().substring(0, 8);
    }

    private ResultActions apply(Session s, String json) throws Exception {
        return mvc.perform(put("/v1/billing/subscription").header("Authorization", s.token())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String evt() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "");
    }

    @Test
    void activeSubscriptionSetsThePlanAndGetShowsIt() throws Exception {
        Session s = signIn();
        mvc.perform(get("/v1/billing").header("Authorization", s.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planId").value("free"))
                .andExpect(jsonPath("$.subscription").doesNotExist());

        apply(s, snapshot(s, evt(), T0, "sub_a", "active", "pro"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applied").value(true))
                .andExpect(jsonPath("$.planId").value("pro"))
                .andExpect(jsonPath("$.subscription.stripeCustomerId").value("cus_" + tag(s)));

        mvc.perform(get("/v1/billing").header("Authorization", s.token()))
                .andExpect(jsonPath("$.planId").value("pro"))
                .andExpect(jsonPath("$.subscription.status").value("active"))
                .andExpect(jsonPath("$.subscription.billingInterval").value("month"));
    }

    @Test
    void anAccountWhoseSubscriptionWouldRenewCannotBeDeleted() throws Exception {
        Session s = signIn();
        apply(s, snapshot(s, evt(), T0, "sub_del", "active", "pro")).andExpect(status().isOk());
        mvc.perform(delete("/v1/account").header("Authorization", s.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("active_subscription"));

        // Cancelled at period end: nothing more will be charged, so the owner may leave now.
        apply(s, snapshot(s, evt(), T0.plusSeconds(10), "sub_del", "active", "pro")
                .replace("\"cancelAtPeriodEnd\":false", "\"cancelAtPeriodEnd\":true")).andExpect(status().isOk());
        mvc.perform(delete("/v1/account").header("Authorization", s.token())).andExpect(status().isNoContent());
    }

    @Test
    void replayedAndOlderEventsChangeNothing() throws Exception {
        Session s = signIn();
        String first = evt();
        apply(s, snapshot(s, first, T0.plusSeconds(60), "sub_b", "active", "pro")).andExpect(jsonPath("$.planId").value("pro"));

        apply(s, snapshot(s, first, T0.plusSeconds(60), "sub_b", "canceled", "pro"))
                .andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.planId").value("pro"));
        apply(s, snapshot(s, evt(), T0, "sub_b", "canceled", "pro"))
                .andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.planId").value("pro"));
    }

    @Test
    void endedSubscriptionFallsBackToFreeButPastDueKeepsThePlan() throws Exception {
        Session s = signIn();
        apply(s, snapshot(s, evt(), T0, "sub_c", "active", "starter")).andExpect(jsonPath("$.planId").value("starter"));
        apply(s, snapshot(s, evt(), T0.plusSeconds(10), "sub_c", "past_due", "starter")).andExpect(jsonPath("$.planId").value("starter"));
        apply(s, snapshot(s, evt(), T0.plusSeconds(20), "sub_c", "canceled", "starter")).andExpect(jsonPath("$.planId").value("free"));
    }

    @Test
    void theOldSubscriptionEndingDoesNotUndoANewerOne() throws Exception {
        Session s = signIn();
        apply(s, snapshot(s, evt(), T0, "sub_new", "active", "premium")).andExpect(jsonPath("$.planId").value("premium"));
        apply(s, snapshot(s, evt(), T0.plusSeconds(5), "sub_old", "canceled", "starter"))
                .andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.planId").value("premium"));
    }

    @Test
    void operatorGrantWinsOverTheSubscription() throws Exception {
        // Other test classes may already have created the granted user in the shared database.
        UUID user = db.sql("SELECT id FROM app_user WHERE email = :email")
                .param("email", GRANTED_EMAIL.toLowerCase())
                .query(UUID.class).optional()
                .orElseGet(() -> db.sql("INSERT INTO app_user (email, name) VALUES (:email, 'Owner') RETURNING id")
                        .param("email", GRANTED_EMAIL.toLowerCase())
                        .query(UUID.class).single());
        String body = mvc.perform(post("/v1/users/me").header("Authorization", new Session(user, null, null).token()))
                .andReturn().getResponse().getContentAsString();
        UUID acct = UUID.fromString(body.replaceAll(".*\"account\":\\{\"id\":\"([0-9a-f-]+)\".*", "$1"));
        Session s = new Session(user, acct, "premium");

        apply(s, snapshot(s, evt(), T0, "sub_g", "canceled", "starter")).andExpect(jsonPath("$.planId").value("premium"));
    }

    @Test
    void onlyOwnersMayApplyAndSnapshotsAreValidated() throws Exception {
        Session owner = signIn();
        UUID member = newUser();
        db.sql("INSERT INTO account_member (account_id, user_id, role) VALUES (:a, :u, 'member')")
                .param("a", owner.accountId()).param("u", member).update();
        apply(new Session(member, owner.accountId(), "free"), snapshot(owner, evt(), T0, "sub_d", "active", "pro"))
                .andExpect(status().isForbidden());

        apply(owner, snapshot(owner, evt(), T0, "sub_d", "active", "beta")).andExpect(status().isUnprocessableEntity());
        apply(owner, snapshot(owner, evt(), T0, "sub_d", "weird", "pro")).andExpect(status().isUnprocessableEntity());
        apply(owner, snapshot(owner, "nope", T0, "sub_d", "active", "pro")).andExpect(status().isUnprocessableEntity());
    }
}
