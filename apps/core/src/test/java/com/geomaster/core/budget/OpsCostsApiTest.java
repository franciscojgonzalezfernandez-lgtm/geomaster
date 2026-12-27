package com.geomaster.core.budget;

import com.geomaster.core.ApiTestSupport;
import com.geomaster.core.auth.TestTokens;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /v1/ops/costs} (budget-guard-backoffice REQ-11, REQ-13). Rows are dated in a far past month
 * (2019-05) that no other test writes, so the totals are exact.
 */
class OpsCostsApiTest extends ApiTestSupport {

    private static OffsetDateTime at(String instant) {
        return OffsetDateTime.ofInstant(Instant.parse(instant), ZoneOffset.UTC);
    }

    private static String opsToken(Session s) {
        String claims = TestTokens.claims(Instant.now(), Duration.ofMinutes(2), s.userId().toString(),
                s.accountId().toString(), s.planId());
        return "Bearer " + TOKENS.sign("EdDSA", "test-key", claims.substring(0, claims.length() - 1) + ",\"scope\":\"ops\"}");
    }

    private UUID llmCall(String engine, String cost, String createdAt) {
        return db.sql("""
                INSERT INTO llm_call (cache_key, engine, model, locale, prompt_sha256, answer_text, cost_chf,
                                      price_version, latency_ms, created_at)
                VALUES (:k, :e, 'fake', 'de', repeat('a', 64), 'answer', CAST(:c AS numeric), 'test', 5, :t)
                RETURNING id
                """).param("k", UUID.randomUUID().toString()).param("e", engine).param("c", cost).param("t", at(createdAt))
                .query(UUID.class).single();
    }

    @Test
    void withoutTheOpsScopeTheEndpointDoesNotExist() throws Exception {
        Session s = signIn();
        mvc.perform(get("/v1/ops/costs").header("Authorization", s.token())).andExpect(status().isNotFound());
        mvc.perform(get("/v1/ops/costs")).andExpect(status().isUnauthorized());
    }

    @Test
    void aBadOrFutureMonthIsRejected() throws Exception {
        Session s = signIn();
        mvc.perform(get("/v1/ops/costs?month=2030-13").header("Authorization", opsToken(s)))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(get("/v1/ops/costs?month=2999-01").header("Authorization", opsToken(s)))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void reportsSpendByProviderAndPurposeWithCostPerAnswerAndTopAccounts() throws Exception {
        Session s = signIn();
        UUID project = idOf(createProject(s, "{\"domain\":\"ops-costs.ch\",\"languages\":[\"de\"],\"country\":\"CH\"}"));

        UUID a = llmCall("openai", "0.04", "2019-05-10T10:00:00Z");
        llmCall("gemini", "0.06", "2019-05-11T10:00:00Z");
        llmCall("claude", "9.99", "2019-06-01T00:00:00Z"); // next month
        db.sql("""
                INSERT INTO answer_extraction (llm_call_id, extractor_version, status, model, price_version, cost_chf, finished_at)
                VALUES (:c, 'ext-1', 'done', 'claude-haiku-5-5', 'test', 0.002, :t)
                """).param("c", a).param("t", at("2019-05-10T10:01:00Z")).update();
        db.sql("""
                INSERT INTO onboarding_llm_call (account_id, project_id, purpose, locale, requested_model, cost_chf,
                                                 price_version, outcome, created_at)
                VALUES (:a, :p, 'prompt_suggestions', 'de', 'claude-sonnet-5-5', 0.03, 'test', 'ok', :t)
                """).param("a", s.accountId()).param("p", project).param("t", at("2019-05-02T08:00:00Z")).update();

        db.sql("INSERT INTO free_check (domain, engine, locale, country, cost_chf, created_at) VALUES ('x.ch', 'gemini', 'de', 'CH', 0.004, :t)")
                .param("t", at("2019-05-03T08:00:00Z")).update();

        // 0.04 + 0.06 + 0.002 + 0.03 + 0.004 = 0.136; answers 2; per answer (0.10 + 0.002) / 2 = 0.051 > 0.05
        mvc.perform(get("/v1/ops/costs?month=2019-05").header("Authorization", opsToken(s)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2019-05"))
                .andExpect(jsonPath("$.spendChf").value(0.136))
                .andExpect(jsonPath("$.answers").value(2))
                .andExpect(jsonPath("$.costPerAnswerChf").value(0.051))
                .andExpect(jsonPath("$.targetCostPerAnswerChf").value(0.05))
                .andExpect(jsonPath("$.aboveTarget").value(true))
                .andExpect(jsonPath("$.byPurpose[?(@.key == 'scan_answers')].calls").value(hasItem(2)))
                .andExpect(jsonPath("$.byPurpose[?(@.key == 'onboarding')].costChf").value(hasItem(0.03)))
                .andExpect(jsonPath("$.byPurpose[?(@.key == 'free_tool')].costChf").value(hasItem(0.004)))
                .andExpect(jsonPath("$.byProvider[?(@.key == 'claude')].costChf").value(hasItem(0.036)))
                .andExpect(jsonPath("$.byProvider[?(@.key == 'gemini')].calls").value(hasItem(1)))
                .andExpect(jsonPath("$.forecast.fixedCostsChf").value(100))
                .andExpect(jsonPath("$.forecast.level").value("NORMAL"))
                .andExpect(jsonPath("$.accounts[0].accountId").value(s.accountId().toString()))
                .andExpect(jsonPath("$.accounts[0].costChf").value(0.03))
                .andExpect(jsonPath("$.projects[0].domain").value("ops-costs.ch"));
    }
}
