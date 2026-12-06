package com.geomaster.core.billing;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads and writes {@code account_billing} and {@code stripe_event}; every query filters by account. */
@Repository
public class BillingRepository {

    private static final String COLUMNS = """
            account_id, stripe_customer_id, stripe_subscription_id, plan_id, billing_interval, currency,
            status, current_period_end, cancel_at_period_end, last_event_created""";

    private final JdbcClient db;

    public BillingRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<AccountBilling> find(UUID accountId) {
        return db.sql("SELECT " + COLUMNS + " FROM account_billing WHERE account_id = :a")
                .param("a", accountId)
                .query(AccountBilling.class)
                .optional();
    }

    /** Records the event; {@code false} when it was already applied (REQ-16). */
    public boolean recordEvent(String eventId, String type, UUID accountId) {
        return db.sql("INSERT INTO stripe_event (id, type, account_id) VALUES (:id, :type, :a) ON CONFLICT (id) DO NOTHING")
                .param("id", eventId)
                .param("type", type)
                .param("a", accountId)
                .update() == 1;
    }

    public void upsert(UUID accountId, SubscriptionSnapshot s) {
        db.sql("""
                INSERT INTO account_billing (account_id, stripe_customer_id, stripe_subscription_id, plan_id,
                    billing_interval, currency, status, current_period_end, cancel_at_period_end, last_event_created)
                VALUES (:a, :customer, :subscription, :plan, :interval, :currency, :status, :periodEnd, :cancel, :created)
                ON CONFLICT (account_id) DO UPDATE SET
                    stripe_customer_id = EXCLUDED.stripe_customer_id,
                    stripe_subscription_id = EXCLUDED.stripe_subscription_id,
                    plan_id = EXCLUDED.plan_id,
                    billing_interval = EXCLUDED.billing_interval,
                    currency = EXCLUDED.currency,
                    status = EXCLUDED.status,
                    current_period_end = EXCLUDED.current_period_end,
                    cancel_at_period_end = EXCLUDED.cancel_at_period_end,
                    last_event_created = EXCLUDED.last_event_created,
                    updated_at = now()
                """)
                .param("a", accountId)
                .param("customer", s.customerId())
                .param("subscription", s.subscriptionId())
                .param("plan", s.planId())
                .param("interval", s.billingInterval())
                .param("currency", s.currency())
                .param("status", s.status())
                .param("periodEnd", timestamp(s.currentPeriodEnd()))
                .param("cancel", s.cancelAtPeriodEnd())
                .param("created", timestamp(s.eventCreated()))
                .update();
    }

    /** Emails of the account's owners, for operator plan grants (REQ-17). */
    public List<String> ownerEmails(UUID accountId) {
        return db.sql("""
                SELECT u.email FROM app_user u JOIN account_member m ON m.user_id = u.id
                WHERE m.account_id = :a AND m.role = 'owner'
                """)
                .param("a", accountId)
                .query(String.class)
                .list();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
