package com.geomaster.core.budget;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Forecast arithmetic and levels (budget-guard-backoffice REQ-3, REQ-5, REQ-6). */
class BudgetPolicyTest {

    private static final BudgetProperties P = BudgetProperties.defaults();

    private static BudgetState at(String now, String spend, String revenue) {
        return BudgetPolicy.evaluate(new BigDecimal(spend), new BigDecimal(revenue), Instant.parse(now), P);
    }

    @Test
    void monthBoundsAreUtc() {
        Instant now = Instant.parse("2027-02-14T23:30:00Z");
        assertThat(BudgetPolicy.monthStart(now)).isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
        assertThat(BudgetPolicy.nextMonthStart(now)).isEqualTo(Instant.parse("2027-03-01T00:00:00Z"));
    }

    @Test
    void halfwayThroughTheMonthDoublesTheSpend() {
        // February 2027 has 28 days: the 15th at 00:00 is exactly half.
        BudgetState s = at("2027-02-15T00:00:00Z", "100", "0");
        assertThat(s.forecastSpendChf()).isEqualByComparingTo("200");
        assertThat(s.forecastLossChf()).isEqualByComparingTo("300"); // 100 fixed + 200
        assertThat(s.level()).isEqualTo(BudgetState.Level.NORMAL);
    }

    @Test
    void freeToolPausesAtTheThresholdAndFreeAccountsAboveTheLimit() {
        // 100 fixed + 2 × 110 = 320 = 0.8 × 400 → free tool paused.
        assertThat(at("2027-02-15T00:00:00Z", "110", "0").level()).isEqualTo(BudgetState.Level.FREE_TOOL_PAUSED);
        // 100 fixed + 2 × 150 = 400, not above the limit.
        assertThat(at("2027-02-15T00:00:00Z", "150", "0").level()).isEqualTo(BudgetState.Level.FREE_TOOL_PAUSED);
        // 100 fixed + 2 × 150.01 > 400.
        assertThat(at("2027-02-15T00:00:00Z", "150.01", "0").level()).isEqualTo(BudgetState.Level.FREE_PAUSED);
    }

    @Test
    void revenueRaisesTheRoomForSpend() {
        BudgetState s = at("2027-02-15T00:00:00Z", "200", "177"); // 100 + 400 − 177 = 323
        assertThat(s.forecastLossChf()).isEqualByComparingTo("323");
        assertThat(s.level()).isEqualTo(BudgetState.Level.FREE_TOOL_PAUSED);
        assertThat(at("2027-02-15T00:00:00Z", "200", "300").level()).isEqualTo(BudgetState.Level.NORMAL);
    }

    @Test
    void firstHoursOfTheMonthCountAsOneDay() {
        // One hour in, CHF 5 spent: extrapolated over 1 day, not 1 hour (5 × 28, not 5 × 672).
        BudgetState s = at("2027-02-01T01:00:00Z", "5", "0");
        assertThat(s.forecastSpendChf()).isEqualByComparingTo("140");
        assertThat(s.level()).isEqualTo(BudgetState.Level.NORMAL);
    }

    @Test
    void fixedCostsAloneCanPauseWhenTheyExceedTheLimit() {
        BudgetProperties tight = new BudgetProperties(true, new BigDecimal("50"), new BigDecimal("100"), null, null, null, null);
        BudgetState s = BudgetPolicy.evaluate(BigDecimal.ZERO, BigDecimal.ZERO, Instant.parse("2027-02-10T00:00:00Z"), tight);
        assertThat(s.level()).isEqualTo(BudgetState.Level.FREE_PAUSED);
    }
}
