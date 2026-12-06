-- Billing (specs/billing T5, REQ-14..18). Mirror of the account's Stripe subscription, written only
-- by core from the snapshots web forwards after verifying Stripe webhooks. No card data is stored.
CREATE TABLE account_billing (
    account_id             uuid        PRIMARY KEY REFERENCES account(id) ON DELETE CASCADE,
    stripe_customer_id     text        NOT NULL UNIQUE,
    stripe_subscription_id text        UNIQUE,
    plan_id                text,       -- plans.json id of the subscribed plan
    billing_interval       text        CHECK (billing_interval IN ('month', 'year')),
    currency               text        CHECK (currency IN ('chf', 'eur')),
    status                 text,       -- Stripe subscription status
    current_period_end     timestamptz,
    cancel_at_period_end   boolean     NOT NULL DEFAULT false,
    last_event_created     timestamptz,
    updated_at             timestamptz NOT NULL DEFAULT now()
);

-- Stripe events already applied: a replay is a no-op (REQ-16).
CREATE TABLE stripe_event (
    id          text        PRIMARY KEY,  -- evt_...
    type        text        NOT NULL,
    account_id  uuid        REFERENCES account(id) ON DELETE SET NULL,
    received_at timestamptz NOT NULL DEFAULT now()
);
