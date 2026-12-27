package com.geomaster.core.budget;

import com.geomaster.core.ApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spend and revenue over a real Postgres (budget-guard-backoffice REQ-1, REQ-2). Rows are dated in a far
 * month so the live guard of the shared test context never sees them.
 */
class SpendRepositoryTest extends ApiTestSupport {

    private static final Instant MONTH = Instant.parse("2031-03-01T00:00:00Z");
    private static final Instant NEXT = Instant.parse("2031-04-01T00:00:00Z");

    @Autowired
    SpendRepository spend;

    private static OffsetDateTime at(String instant) {
        return OffsetDateTime.ofInstant(Instant.parse(instant), ZoneOffset.UTC);
    }

    private UUID llmCall(String cost, String createdAt) {
        return db.sql("""
                INSERT INTO llm_call (cache_key, engine, model, locale, prompt_sha256, answer_text, cost_chf,
                                      price_version, latency_ms, created_at)
                VALUES (:k, 'openai', 'fake', 'de', repeat('a', 64), 'answer', CAST(:c AS numeric), 'test', 5, :t)
                RETURNING id
                """).param("k", UUID.randomUUID().toString()).param("c", cost).param("t", at(createdAt))
                .query(UUID.class).single();
    }

    @Test
    void sumsEveryCostTableInsideTheMonthOnly() throws Exception {
        assertThat(spend.spendChf(MONTH, NEXT)).isEqualByComparingTo("0");

        Session s = signIn();
        UUID project = idOf(createProject(s, "{\"domain\":\"spend-test.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}"));

        UUID call = llmCall("0.04", "2031-03-10T10:00:00Z");
        llmCall("9.99", "2031-02-28T23:59:59Z"); // previous month
        llmCall("9.99", "2031-04-01T00:00:00Z"); // next month
        db.sql("""
                INSERT INTO answer_extraction (llm_call_id, extractor_version, status, model, price_version, cost_chf, finished_at)
                VALUES (:c, 'ext-1', 'done', 'fake', 'test', 0.002, :t)
                """).param("c", call).param("t", at("2031-03-10T10:01:00Z")).update();
        db.sql("""
                INSERT INTO onboarding_llm_call (account_id, project_id, purpose, locale, requested_model, cost_chf,
                                                 price_version, outcome, created_at)
                VALUES (:a, :p, 'prompt_suggestions', 'de', 'fake', 0.03, 'test', 'ok', :t)
                """).param("a", s.accountId()).param("p", project).param("t", at("2031-03-02T08:00:00Z")).update();
        db.sql("""
                INSERT INTO rag_embedding_call (account_id, project_id, purpose, model, cost_chf, outcome, created_at)
                VALUES (:a, :p, 'index', 'fake', 0.001, 'ok', :t)
                """).param("a", s.accountId()).param("p", project).param("t", at("2031-03-31T23:59:59Z")).update();

        db.sql("INSERT INTO free_check (domain, engine, locale, country, cost_chf, created_at) VALUES ('x.ch', 'openai', 'de', 'CH', 0.004, :t)")
                .param("t", at("2031-03-05T08:00:00Z")).update();

        assertThat(spend.spendChf(MONTH, NEXT)).isEqualByComparingTo("0.077");
    }

    @Test
    void revenueCountsActiveAndTrialingAtPlanPriceTimesFactor() throws Exception {
        BigDecimal before = spend.paidRevenueChf(BigDecimal.ONE);
        subscribe(signIn(), "pro", "active");
        subscribe(signIn(), "starter", "trialing");
        subscribe(signIn(), "premium", "canceled");
        subscribe(signIn(), "premium", "past_due");

        assertThat(spend.paidRevenueChf(BigDecimal.ONE).subtract(before)).isEqualByComparingTo("228"); // 169 + 59
        assertThat(spend.paidRevenueChf(new BigDecimal("0.6")))
                .isEqualByComparingTo(before.add(new BigDecimal("228")).multiply(new BigDecimal("0.6")));
    }

    @Test
    void planIdOfAnAccount() throws Exception {
        Session s = signIn();
        assertThat(spend.planId(s.accountId())).contains("free");
        assertThat(spend.planId(UUID.randomUUID())).isEmpty();
    }

    private void subscribe(Session s, String plan, String status) {
        db.sql("""
                INSERT INTO account_billing (account_id, stripe_customer_id, plan_id, status)
                VALUES (:a, :c, :p, :s)
                """).param("a", s.accountId()).param("c", "cus_" + UUID.randomUUID()).param("p", plan)
                .param("s", status).update();
    }
}
