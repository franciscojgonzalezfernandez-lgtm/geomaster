package com.geomaster.core.billing;

import java.time.Instant;

/**
 * A Stripe subscription as web read it from Stripe after a verified webhook event (REQ-14). Web
 * re-reads the subscription instead of trusting the event body, so the latest state always wins.
 */
public record SubscriptionSnapshot(
        String eventId,
        String eventType,
        Instant eventCreated,
        String customerId,
        String subscriptionId,
        String status,
        String planId,
        String billingInterval,
        String currency,
        Instant currentPeriodEnd,
        boolean cancelAtPeriodEnd) {}
