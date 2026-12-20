package com.geomaster.core.budget;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * The budget guard (FR-OPS-02, budget-guard-backoffice REQ-5..REQ-10): forecasts the month's loss and,
 * past the threshold, pauses the free tool; past the limit, also every scan, recommendation writing,
 * indexing and artifact of {@code free} accounts. Accounts on any other plan (paid, {@code beta},
 * {@code enterprise}) are never refused here (REQ-7).
 *
 * <p>The state is recomputed at most once per {@code refresh}. A failed spend query keeps the last state,
 * or allows when there is none (REQ-9): plan limits and provider caps still hold, and paid work must not
 * stop because a read failed.
 */
public final class ForecastBudgetGuard implements BudgetGuard {

    public static final String FREE_PLAN = "free";
    public static final String FREE_SCANS_PAUSED = "free_scans_paused";
    public static final String FREE_TOOL_PAUSED = "free_tool_paused";

    private static final Logger log = LoggerFactory.getLogger(ForecastBudgetGuard.class);

    private final SpendSource spend;
    private final BudgetProperties properties;
    private final Clock clock;

    private BudgetState state;
    private Instant computedAt;

    public ForecastBudgetGuard(SpendSource spend, BudgetProperties properties, Clock clock) {
        this.spend = spend;
        this.properties = properties;
        this.clock = clock;
    }

    /** The current state, recomputed when older than {@code refresh}; {@code null} only before a first successful read. */
    public synchronized BudgetState state() {
        Instant now = clock.instant();
        if (computedAt != null && now.isBefore(computedAt.plus(properties.refresh()))) {
            return state;
        }
        try {
            BudgetState next = BudgetPolicy.evaluate(
                    spend.spendChf(BudgetPolicy.monthStart(now), now),
                    spend.paidRevenueChf(properties.revenueFactor()), now, properties);
            BudgetState.Level before = state == null ? BudgetState.Level.NORMAL : state.level();
            if (next.level() != before) {
                log.warn("budget guard level {} -> {}: spend {} CHF, revenue {} CHF, forecast spend {} CHF, forecast loss {} CHF (limit {})",
                        before, next.level(), next.spendChf(), next.revenueChf(), next.forecastSpendChf(),
                        next.forecastLossChf(), properties.monthlyLossLimitChf());
            }
            state = next;
        } catch (RuntimeException e) {
            log.error("budget guard: cannot read spend, keeping {}", state == null ? "allow" : state.level(), e);
        }
        computedAt = now;
        return state;
    }

    private BudgetState.Level level() {
        BudgetState s = state();
        return s == null ? BudgetState.Level.NORMAL : s.level();
    }

    @Override
    public Decision allowScan(UUID accountId, String planId) {
        return freeWork(planId);
    }

    @Override
    public Decision allowRecommendationWriting(UUID accountId) {
        return freeWork(accountId);
    }

    @Override
    public Decision allowIndexing(UUID accountId) {
        return freeWork(accountId);
    }

    @Override
    public Decision allowArtifact(UUID accountId) {
        return freeWork(accountId);
    }

    @Override
    public Decision allowFreeTool() {
        return level() == BudgetState.Level.NORMAL ? Decision.allow() : Decision.refuse(FREE_TOOL_PAUSED);
    }

    private Decision freeWork(UUID accountId) {
        // Only free accounts can be refused: read the plan only when the guard is pausing them.
        if (level() != BudgetState.Level.FREE_PAUSED) {
            return Decision.allow();
        }
        return freeWork(spend.planId(accountId).orElse(FREE_PLAN));
    }

    private Decision freeWork(String planId) {
        if (!FREE_PLAN.equals(planId) || level() != BudgetState.Level.FREE_PAUSED) {
            return Decision.allow();
        }
        return Decision.refuse(FREE_SCANS_PAUSED);
    }
}
