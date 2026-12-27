package com.geomaster.core.budget;

import com.geomaster.core.plans.Plan;
import com.geomaster.core.plans.Plans;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Month spend and paid revenue for the budget guard (budget-guard-backoffice REQ-1, REQ-2).
 *
 * <p>Spend is global, not per account: {@code llm_call} and {@code answer_extraction} are shared across
 * accounts (FR-SCN-04), so their sum is what the providers bill. Rows count in the month they were
 * created (provider calls) or finished (extraction, artifacts).
 */
public final class SpendRepository implements SpendSource {

    /** Subscription statuses that pay this month (billing REQ-15 keeps {@code past_due} on its plan, unpaid). */
    private static final List<String> PAYING = List.of("active", "trialing");

    private static final String SPEND = """
            SELECT COALESCE((SELECT sum(cost_chf) FROM llm_call
                              WHERE created_at >= :from AND created_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM answer_extraction
                              WHERE finished_at >= :from AND finished_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM onboarding_llm_call
                              WHERE created_at >= :from AND created_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM recommendation_llm_call
                              WHERE created_at >= :from AND created_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM rag_embedding_call
                              WHERE created_at >= :from AND created_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM artifact
                              WHERE finished_at >= :from AND finished_at < :to), 0)
                 + COALESCE((SELECT sum(cost_chf) FROM free_check
                              WHERE created_at >= :from AND created_at < :to), 0)
            """;

    private final JdbcClient db;
    private final Plans plans;

    public SpendRepository(JdbcClient db, Plans plans) {
        this.db = db;
        this.plans = plans;
    }

    @Override
    public BigDecimal spendChf(Instant from, Instant to) {
        return db.sql(SPEND)
                .param("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .param("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC))
                .query(BigDecimal.class).single();
    }

    @Override
    public BigDecimal paidRevenueChf(BigDecimal factor) {
        List<String> planIds = db.sql("SELECT plan_id FROM account_billing WHERE status IN (:s) AND plan_id IS NOT NULL")
                .param("s", PAYING).query(String.class).list();
        BigDecimal monthly = BigDecimal.ZERO;
        for (String id : planIds) {
            Integer price = plans.find(id).map(Plan::priceChfMonthly).orElse(null);
            if (price != null) {
                monthly = monthly.add(BigDecimal.valueOf(price));
            }
        }
        return monthly.multiply(factor);
    }

    @Override
    public Optional<String> planId(UUID accountId) {
        return db.sql("SELECT plan_id FROM account WHERE id = :a").param("a", accountId).query(String.class).optional();
    }
}
