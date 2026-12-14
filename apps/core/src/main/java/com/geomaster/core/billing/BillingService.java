package com.geomaster.core.billing;

import com.geomaster.core.accounts.Account;
import com.geomaster.core.accounts.AccountRepository;
import com.geomaster.core.accounts.PlanGrants;
import com.geomaster.core.api.ForbiddenException;
import com.geomaster.core.api.InvalidInputException;
import com.geomaster.core.api.NotFoundException;
import com.geomaster.core.plans.Plan;
import com.geomaster.core.plans.Plans;
import com.geomaster.core.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Applies Stripe subscription snapshots to the current account (specs/billing T5, REQ-14..18) and
 * decides its effective plan: an operator grant wins, then a live subscription, then {@code free}.
 */
@Service
public class BillingService {

    /** Statuses that keep the subscribed plan (REQ-15); {@code past_due} keeps it while Stripe retries. */
    static final Set<String> LIVE = Set.of("active", "trialing", "past_due");
    static final Set<String> KNOWN = Set.of(
            "active", "trialing", "past_due", "canceled", "unpaid", "incomplete", "incomplete_expired", "paused");
    static final String FREE = "free";

    public record Result(Account account, Optional<AccountBilling> billing, boolean applied) {}

    private final BillingRepository billing;
    private final AccountRepository accounts;
    private final PlanGrants grants;
    private final Plans plans;

    public BillingService(BillingRepository billing, AccountRepository accounts, PlanGrants grants, Plans plans) {
        this.billing = billing;
        this.accounts = accounts;
        this.grants = grants;
        this.plans = plans;
    }

    /** The current account's plan and subscription mirror. */
    @Transactional(readOnly = true)
    public Result current() {
        Account account = accounts.findForMember(TenantContext.accountId(), TenantContext.userId())
                .orElseThrow(() -> new NotFoundException("account"));
        return new Result(account, billing.find(account.id()), true);
    }

    /**
     * Stores a snapshot and moves the account's plan. A replayed event, an event older than the
     * last one applied, or a terminal event for a subscription that was already replaced changes
     * nothing (REQ-16). Only an owner's token is accepted (REQ-22).
     */
    @Transactional
    public Result apply(SubscriptionSnapshot s) {
        validate(s);
        UUID userId = TenantContext.userId();
        Account account = accounts.lockForMember(TenantContext.accountId(), userId)
                .orElseThrow(() -> new NotFoundException("account"));
        if (!accounts.isOwner(account.id(), userId)) {
            throw new ForbiddenException("only an account owner can change billing");
        }
        Optional<AccountBilling> existing = billing.find(account.id());
        if (!billing.recordEvent(s.eventId(), s.eventType(), account.id()) || superseded(existing, s)) {
            return new Result(account, existing, false);
        }
        billing.upsert(account.id(), s);
        String effective = effectivePlan(account.id(), s);
        if (!effective.equals(account.planId())) {
            account = accounts.updatePlan(account.id(), effective);
        }
        return new Result(account, billing.find(account.id()), true);
    }

    private static boolean superseded(Optional<AccountBilling> existing, SubscriptionSnapshot s) {
        if (existing.isEmpty()) {
            return false;
        }
        AccountBilling current = existing.get();
        if (current.lastEventCreated() != null && s.eventCreated().isBefore(current.lastEventCreated())) {
            return true;
        }
        // The old subscription ending must not undo a newer one that is live.
        return current.stripeSubscriptionId() != null
                && !current.stripeSubscriptionId().equals(s.subscriptionId())
                && LIVE.contains(current.status())
                && !LIVE.contains(s.status());
    }

    String effectivePlan(UUID accountId, SubscriptionSnapshot s) {
        for (String email : billing.ownerEmails(accountId)) {
            Optional<String> granted = grants.planFor(email);
            if (granted.isPresent()) {
                return granted.get();
            }
        }
        return LIVE.contains(s.status()) ? s.planId() : FREE;
    }

    private void validate(SubscriptionSnapshot s) {
        if (s == null) {
            throw new InvalidInputException("body", "missing snapshot");
        }
        require(s.eventId() != null && s.eventId().startsWith("evt_"), "eventId", "must be a Stripe event id");
        require(s.eventType() != null && !s.eventType().isBlank(), "eventType", "is required");
        require(s.eventCreated() != null, "eventCreated", "is required");
        require(s.customerId() != null && s.customerId().startsWith("cus_"), "customerId", "must be a Stripe customer id");
        require(s.subscriptionId() != null && s.subscriptionId().startsWith("sub_"), "subscriptionId", "must be a Stripe subscription id");
        require(s.status() != null && KNOWN.contains(s.status()), "status", "unknown subscription status");
        require("month".equals(s.billingInterval()) || "year".equals(s.billingInterval()), "billingInterval", "must be month or year");
        require("chf".equals(s.currency()) || "eur".equals(s.currency()), "currency", "must be chf or eur");
        Optional<Plan> plan = s.planId() == null ? Optional.empty() : plans.find(s.planId());
        require(plan.isPresent() && plan.get().selfServe() && plan.get().priceChfMonthly() != null
                && plan.get().priceChfMonthly() > 0, "planId", "must be a self-serve paid plan");
    }

    private static void require(boolean ok, String field, String message) {
        if (!ok) {
            throw new InvalidInputException(field, field + " " + message);
        }
    }
}
