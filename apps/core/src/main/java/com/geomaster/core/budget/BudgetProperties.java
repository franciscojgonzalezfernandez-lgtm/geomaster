package com.geomaster.core.budget;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Budget guard settings (budget-guard-backoffice REQ-4). The defaults are the PRD's: a month may lose at
 * most CHF 400 with about CHF 100 of fixed costs; paid revenue is counted at the early-bird price (0.6),
 * a lower bound for monthly, annual and discounted subscriptions.
 *
 * <pre>
 * geomaster.budget.enabled=true
 * geomaster.budget.monthly-loss-limit-chf=400
 * geomaster.budget.fixed-costs-chf=100
 * geomaster.budget.revenue-factor=0.6
 * geomaster.budget.free-tool-threshold=0.8
 * geomaster.budget.refresh=1m
 * geomaster.budget.target-cost-per-answer-chf=0.05   # backoffice flag (REQ-13)
 * </pre>
 */
@ConfigurationProperties("geomaster.budget")
public record BudgetProperties(Boolean enabled, BigDecimal monthlyLossLimitChf, BigDecimal fixedCostsChf,
                               BigDecimal revenueFactor, BigDecimal freeToolThreshold, Duration refresh,
                               BigDecimal targetCostPerAnswerChf) {

    public BudgetProperties {
        enabled = enabled == null || enabled;
        monthlyLossLimitChf = monthlyLossLimitChf == null ? new BigDecimal("400") : monthlyLossLimitChf;
        fixedCostsChf = fixedCostsChf == null ? new BigDecimal("100") : fixedCostsChf;
        revenueFactor = revenueFactor == null ? new BigDecimal("0.6") : revenueFactor;
        freeToolThreshold = freeToolThreshold == null ? new BigDecimal("0.8") : freeToolThreshold;
        refresh = refresh == null ? Duration.ofMinutes(1) : refresh;
        targetCostPerAnswerChf = targetCostPerAnswerChf == null ? new BigDecimal("0.05") : targetCostPerAnswerChf;
        if (monthlyLossLimitChf.signum() < 0 || fixedCostsChf.signum() < 0) {
            throw new IllegalArgumentException("geomaster.budget limits must be >= 0");
        }
        if (revenueFactor.signum() < 0 || revenueFactor.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("geomaster.budget.revenue-factor must be in [0, 1]");
        }
        if (freeToolThreshold.signum() <= 0 || freeToolThreshold.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("geomaster.budget.free-tool-threshold must be in (0, 1]");
        }
        if (refresh.isNegative()) {
            throw new IllegalArgumentException("geomaster.budget.refresh must be >= 0");
        }
    }

    /** The defaults, for tests and for code paths without Spring binding. */
    public static BudgetProperties defaults() {
        return new BudgetProperties(null, null, null, null, null, null, null);
    }
}
