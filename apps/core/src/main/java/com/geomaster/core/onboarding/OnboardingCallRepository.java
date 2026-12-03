package com.geomaster.core.onboarding;

import com.geomaster.core.tenant.TenantContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.UUID;

/** Cost record of onboarding LLM calls (onboarding-agent REQ-8); scoped to the current account. */
@Repository
public class OnboardingCallRepository {

    /** One call as recorded; {@code model} is null when the provider never answered. */
    public record Call(UUID projectId, String locale, String requestedModel, String model, long inputTokens,
                       long outputTokens, BigDecimal costChf, String priceVersion, long latencyMs, String outcome) {}

    private final JdbcClient db;

    public OnboardingCallRepository(JdbcClient db) {
        this.db = db;
    }

    public void record(Call c) {
        db.sql("""
                INSERT INTO onboarding_llm_call (account_id, project_id, purpose, locale, requested_model, model,
                    input_tokens, output_tokens, cost_chf, price_version, latency_ms, outcome)
                VALUES (:accountId, :projectId, 'prompt_suggestions', :locale, :requestedModel, :model,
                    :inputTokens, :outputTokens, :cost, :priceVersion, :latencyMs, :outcome)
                """)
                .param("accountId", TenantContext.accountId()).param("projectId", c.projectId())
                .param("locale", c.locale()).param("requestedModel", c.requestedModel()).param("model", c.model())
                .param("inputTokens", Math.toIntExact(c.inputTokens())).param("outputTokens", Math.toIntExact(c.outputTokens()))
                .param("cost", c.costChf()).param("priceVersion", c.priceVersion())
                .param("latencyMs", Math.toIntExact(Math.min(c.latencyMs(), Integer.MAX_VALUE))).param("outcome", c.outcome())
                .update();
    }
}
