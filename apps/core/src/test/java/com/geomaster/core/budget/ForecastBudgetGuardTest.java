package com.geomaster.core.budget;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Who the guard refuses, caching and failure handling (budget-guard-backoffice REQ-5..REQ-9). */
class ForecastBudgetGuardTest {

    /** Mid-February 2027: the forecast doubles month-to-date spend. */
    private static final Instant NOW = Instant.parse("2027-02-15T00:00:00Z");

    static final class FakeSpend implements SpendSource {
        BigDecimal spend = BigDecimal.ZERO;
        BigDecimal revenue = BigDecimal.ZERO;
        RuntimeException failure;
        int reads;
        final Map<UUID, String> plans = new HashMap<>();

        @Override
        public BigDecimal spendChf(Instant from, Instant to) {
            reads++;
            if (failure != null) {
                throw failure;
            }
            assertThat(from).isEqualTo(Instant.parse("2027-02-01T00:00:00Z"));
            return spend;
        }

        @Override
        public BigDecimal paidRevenueChf(BigDecimal factor) {
            return revenue;
        }

        @Override
        public Optional<String> planId(UUID accountId) {
            return Optional.ofNullable(plans.get(accountId));
        }
    }

    static final class MutableClock extends Clock {
        Instant now = NOW;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final FakeSpend spend = new FakeSpend();
    private final MutableClock clock = new MutableClock();
    private final ForecastBudgetGuard guard = new ForecastBudgetGuard(spend, BudgetProperties.defaults(), clock);

    private UUID account(String plan) {
        UUID id = UUID.randomUUID();
        spend.plans.put(id, plan);
        return id;
    }

    @Test
    void normalAllowsEverything() {
        spend.spend = new BigDecimal("50"); // 100 + 100 = 200
        UUID free = account("free");
        assertThat(guard.allowScan(free, "free").allowed()).isTrue();
        assertThat(guard.allowRecommendationWriting(free).allowed()).isTrue();
        assertThat(guard.allowFreeTool().allowed()).isTrue();
    }

    @Test
    void nearTheLimitOnlyTheFreeToolPauses() {
        spend.spend = new BigDecimal("120"); // 100 + 240 = 340 ≥ 320
        UUID free = account("free");
        assertThat(guard.allowFreeTool()).isEqualTo(BudgetGuard.Decision.refuse("free_tool_paused"));
        assertThat(guard.allowScan(free, "free").allowed()).isTrue();
        assertThat(guard.allowIndexing(free).allowed()).isTrue();
    }

    @Test
    void overTheLimitFreeAccountsPauseAndPaidOrBetaNever() {
        spend.spend = new BigDecimal("200"); // 100 + 400 = 500 > 400
        UUID free = account("free");
        assertThat(guard.allowScan(free, "free")).isEqualTo(BudgetGuard.Decision.refuse("free_scans_paused"));
        assertThat(guard.allowRecommendationWriting(free).allowed()).isFalse();
        assertThat(guard.allowIndexing(free).allowed()).isFalse();
        assertThat(guard.allowArtifact(free).allowed()).isFalse();
        assertThat(guard.allowFreeTool().allowed()).isFalse();

        for (String plan : new String[] {"starter", "pro", "premium", "beta", "enterprise"}) {
            UUID paid = account(plan);
            assertThat(guard.allowScan(paid, plan).allowed()).as(plan).isTrue();
            assertThat(guard.allowRecommendationWriting(paid).allowed()).as(plan).isTrue();
            assertThat(guard.allowIndexing(paid).allowed()).as(plan).isTrue();
            assertThat(guard.allowArtifact(paid).allowed()).as(plan).isTrue();
        }
    }

    @Test
    void stateIsReusedWithinTheRefreshAndRecomputedAfter() {
        spend.spend = new BigDecimal("200");
        UUID free = account("free");
        assertThat(guard.allowScan(free, "free").allowed()).isFalse();
        spend.spend = BigDecimal.ZERO;
        clock.now = NOW.plusSeconds(30);
        assertThat(guard.allowScan(free, "free").allowed()).isFalse();
        int reads = spend.reads;
        clock.now = NOW.plus(Duration.ofMinutes(2));
        assertThat(guard.allowScan(free, "free").allowed()).isTrue();
        assertThat(spend.reads).isEqualTo(reads + 1);
    }

    @Test
    void aFailedReadAllowsWithoutStateAndKeepsTheLastStateOtherwise() {
        UUID free = account("free");
        spend.failure = new IllegalStateException("db down");
        assertThat(guard.allowScan(free, "free").allowed()).isTrue();
        assertThat(guard.state()).isNull();

        spend.failure = null;
        spend.spend = new BigDecimal("200");
        clock.now = NOW.plus(Duration.ofMinutes(2));
        assertThat(guard.allowScan(free, "free").allowed()).isFalse();

        spend.failure = new IllegalStateException("db down");
        clock.now = NOW.plus(Duration.ofMinutes(4));
        assertThat(guard.allowScan(free, "free").allowed()).isFalse();
        assertThat(guard.state().level()).isEqualTo(BudgetState.Level.FREE_PAUSED);
    }

    @Test
    void anUnknownAccountIsTreatedAsFree() {
        spend.spend = new BigDecimal("200");
        assertThat(guard.allowArtifact(UUID.randomUUID()).allowed()).isFalse();
    }
}
