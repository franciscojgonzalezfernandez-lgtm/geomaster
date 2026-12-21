package com.geomaster.core.budget;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Backoffice view of a month's provider costs (budget-guard-backoffice REQ-11, REQ-13). */
@Schema(name = "OpsCosts")
public record OpsCosts(
        String month,
        Instant from,
        Instant to,
        BigDecimal spendChf,
        List<Line> byProvider,
        List<Line> byPurpose,
        long answers,
        BigDecimal costPerAnswerChf,
        BigDecimal targetCostPerAnswerChf,
        boolean aboveTarget,
        Forecast forecast,
        List<AccountCost> accounts,
        List<ProjectCost> projects) {

    /** A provider ({@code openai}, {@code gemini}, {@code claude}, {@code other}) or a purpose, with its calls and cost. */
    @Schema(name = "OpsCostLine")
    public record Line(String key, long calls, BigDecimal costChf) {}

    /**
     * The guard's forecast for the month. Revenue is today's paying subscriptions (there is no revenue
     * history); for a past month the forecast spend is its actual spend.
     */
    @Schema(name = "OpsForecast")
    public record Forecast(BigDecimal revenueChf, BigDecimal fixedCostsChf, BigDecimal forecastSpendChf,
                           BigDecimal forecastLossChf, BigDecimal limitChf, BudgetState.Level level) {}

    /** Cost attributed to an account: its scan answers (cache hits cost 0), onboarding, writing, indexing, artifacts. */
    @Schema(name = "OpsAccountCost")
    public record AccountCost(UUID accountId, String name, String planId, BigDecimal costChf, long answers,
                              BigDecimal costPerAnswerChf) {}

    @Schema(name = "OpsProjectCost")
    public record ProjectCost(UUID projectId, UUID accountId, String domain, BigDecimal costChf, long answers,
                              BigDecimal costPerAnswerChf) {}
}
