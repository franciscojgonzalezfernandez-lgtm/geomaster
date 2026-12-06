package com.geomaster.core.billing;

import java.time.Instant;
import java.util.UUID;

/** The stored mirror of an account's Stripe subscription (one row per account). */
public record AccountBilling(
        UUID accountId,
        String stripeCustomerId,
        String stripeSubscriptionId,
        String planId,
        String billingInterval,
        String currency,
        String status,
        Instant currentPeriodEnd,
        boolean cancelAtPeriodEnd,
        Instant lastEventCreated) {}
