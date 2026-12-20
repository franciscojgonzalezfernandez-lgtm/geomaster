package com.geomaster.core.budget;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

/**
 * Pure forecast of the month's loss (budget-guard-backoffice REQ-3, REQ-5, REQ-6): month-to-date spend
 * is extrapolated linearly to the end of the UTC month, elapsed time counted as at least one day so the
 * first hours of a month do not explode the forecast.
 *
 * <pre>
 * forecastLoss = fixedCosts + spend × (monthLength / max(elapsed, 1 day)) − revenue
 * </pre>
 */
public final class BudgetPolicy {

    private static final long DAY_SECONDS = Duration.ofDays(1).toSeconds();

    private BudgetPolicy() {
    }

    /** First instant of the UTC month that contains {@code now}. */
    public static Instant monthStart(Instant now) {
        return YearMonth.from(now.atZone(ZoneOffset.UTC)).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** First instant of the UTC month after the one that contains {@code now}. */
    public static Instant nextMonthStart(Instant now) {
        return YearMonth.from(now.atZone(ZoneOffset.UTC)).plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    public static BudgetState evaluate(BigDecimal spendChf, BigDecimal revenueChf, Instant now, BudgetProperties p) {
        Instant start = monthStart(now);
        long monthSeconds = Duration.between(start, nextMonthStart(now)).toSeconds();
        long elapsedSeconds = Math.max(Duration.between(start, now).toSeconds(), DAY_SECONDS);
        BigDecimal forecastSpend = spendChf.multiply(BigDecimal.valueOf(monthSeconds))
                .divide(BigDecimal.valueOf(elapsedSeconds), 6, RoundingMode.HALF_UP);
        BigDecimal forecastLoss = p.fixedCostsChf().add(forecastSpend).subtract(revenueChf);

        BudgetState.Level level;
        if (forecastLoss.compareTo(p.monthlyLossLimitChf()) > 0) {
            level = BudgetState.Level.FREE_PAUSED;
        } else if (forecastLoss.compareTo(p.monthlyLossLimitChf().multiply(p.freeToolThreshold())) >= 0) {
            level = BudgetState.Level.FREE_TOOL_PAUSED;
        } else {
            level = BudgetState.Level.NORMAL;
        }
        return new BudgetState(spendChf, revenueChf, forecastSpend, forecastLoss, level);
    }
}
