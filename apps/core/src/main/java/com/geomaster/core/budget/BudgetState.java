package com.geomaster.core.budget;

import java.math.BigDecimal;

/**
 * The month's spend, revenue and forecast loss in CHF, and the guard level they lead to
 * (budget-guard-backoffice REQ-3, REQ-5, REQ-6).
 */
public record BudgetState(BigDecimal spendChf, BigDecimal revenueChf, BigDecimal forecastSpendChf,
                          BigDecimal forecastLossChf, Level level) {

    public enum Level {
        /** Everything runs. */
        NORMAL,
        /** Forecast loss at or above the free-tool threshold: the anonymous free tool is refused. */
        FREE_TOOL_PAUSED,
        /** Forecast loss above the limit: the free tool and all work of {@code free} accounts are refused. */
        FREE_PAUSED
    }
}
