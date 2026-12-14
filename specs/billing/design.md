# Billing and pricing — Design

Implements: REQ-1..26  ·  Constrained by: ADR-0010 (Stripe Billing, Checkout, Portal, Tax), ADR-0005 (Flyway in core owns the schema), ADR-0016 (OpenAPI contract), ADR-0017 (service tokens), ADR-0002 (static-first web)

## Overview

Prices and limits come from one file, `packages/plans/plans.json`. A script turns it into the Stripe catalog. The public pricing page renders it on the server. Web talks to Stripe (Checkout, Portal, webhook); core owns the database, so web forwards a normalised subscription snapshot to core, which stores it and sets `account.plan_id`.

```mermaid
flowchart LR
  plans[(plans.json)] --> page[web /pricing]
  plans --> script[scripts/stripe-catalog.sh]
  script --> stripe[Stripe catalog]
  page -- "Choose plan" --> checkout[web POST /api/billing/checkout]
  checkout --> stripe
  stripe -- webhook --> hook[web POST /api/stripe/webhook]
  hook -- "verify signature, re-read subscription" --> stripe
  hook -- "PUT /v1/billing/subscription (owner service token)" --> core[core BillingService]
  core --> db[(account_billing, stripe_event, account.plan_id)]
  portal[web POST /api/billing/portal] --> stripe
```

ADR-0010 says webhooks are "handled in `apps/web` and mirrored to the database". This design keeps that: web receives and verifies them, and the mirror is written by core, because only core writes tenant tables (architecture boundaries). No ADR change is needed.

## Components and interfaces

### `packages/plans`

A new root block next to `plans` (core's `Plans` reads only `plans`, so its strict field check is unaffected):

```json
"billing": {
  "annualMonthsCharged": 10,
  "earlyBird": { "couponId": "earlybird-40-6m", "percentOff": 40, "durationMonths": 6, "maxRedemptions": 20, "promotionCode": "EARLYBIRD", "open": true },
  "consultingBookingUrl": null
}
```

TS helpers: `paidPlans()`, `priceFor(planId, interval)` (annual = monthly × `annualMonthsCharged`), `earlyBirdPrice(...)`, `lookupKey(planId, interval)` → `geomaster_<plan>_chf_<month|year>`, `planFromLookupKey(key)`. Stripe price ids are never stored in the repo: lookup keys find them, so test and live use the same code.

Prices exist only in CHF (owner decision, 2026-12-14). Checkout sets `adaptive_pricing[enabled]`: Stripe shows and charges a foreign buyer in their local currency at its current rate, and settles the CHF amount to GEOMASTER. The buyer pays the conversion fee (2 to 4 %, inside the rate), can switch back to CHF, and the local amount can change at each renewal. Stripe objects keep `currency: chf`.

### `scripts/stripe-catalog.sh`

Idempotent, uses the Stripe CLI (`--project-name geomaster` for the test sandbox, `--live` for live). For each self-serve paid plan: product `geomaster_<plan>` (metadata `plan_id`), and two prices (CHF, month and year) with lookup keys. A price whose amount changed gets a new price and `transfer_lookup_key=true`. Also the early-bird coupon (`percent_off 40`, `duration repeating`, `duration_in_months 6`, `max_redemptions 20`), promotion code `EARLYBIRD`, and a Customer Portal configuration (plan switch between the three products, both intervals, cancel at period end, invoice history, payment method update). Stripe Tax settings are in "Cost and limits".

### Web (`apps/web`)

| Piece | What it does |
| --- | --- |
| `app/[locale]/pricing/page.tsx` | Server component; radio inputs switch the interval without client JavaScript; renders plan cards + comparison table; JSON-LD via `lib/seo.ts`; strings under `pricing.*` in `packages/i18n` |
| `lib/stripe.ts` | `server-only`; Stripe SDK client from `STRIPE_SECRET_KEY`; `priceByLookupKey` cached per request |
| `api/billing/checkout/route.ts` | POST form (plan, interval). Requires session and `owner` role. Redirects to Portal if a live subscription exists (REQ-11). Creates Checkout Session: `mode=subscription`, `client_reference_id`=account id, `subscription_data.metadata.account_id`, `customer` or `customer_email`, `locale`, `automatic_tax`, `billing_address_collection=required`, `tax_id_collection`, `discounts` = early-bird coupon when open else `allow_promotion_codes` |
| `billing/change/route.ts` | POST form (plan); owner only; Billing Portal session with `flow_data` `subscription_update_confirm`, or `subscription_cancel` for Free, and a redirect back. Falls back to the portal home page when Stripe refuses the flow (REQ-33) |
| `settings/billing/change` | Downgrade page (REQ-34). `lib/plan-change.ts` compares `plans.json` limits with `lib/plan-usage.ts` (one read-only query) and follows the order `ScanPlanner` uses to drop languages, engines and prompts |
| `api/billing/portal/route.ts` | POST; owner only; Billing Portal session for the account's customer |
| `api/stripe/webhook/route.ts` | Node runtime, raw body, `constructEvent` with `STRIPE_WEBHOOK_SECRET`; handles `checkout.session.completed`, `customer.subscription.created/updated/deleted`, `invoice.payment_failed`, `invoice.paid`; re-reads the subscription; calls core; 2xx only after core accepts |
| `app/[locale]/settings/billing/page.tsx` | Billing page (REQ-19), past-due banner source (REQ-21), Premium booking link (REQ-26) |

Signed-out "Choose plan" goes to `/{locale}/signin?next=/api/billing/checkout?...` (GET form re-posted after sign-in).

### Core (`apps/core`)

- `BillingController`: `PUT /v1/billing/subscription` (owner only), `GET /v1/billing` (members: effective plan and billing row).
- `BillingService`: upsert in one transaction: insert `stripe_event` (conflict → no-op, REQ-16); skip if `event_created` is older than the stored `last_event_created`; upsert `account_billing`; compute effective plan = grant (REQ-17) › subscription plan if status in (`active`,`trialing`,`past_due`) › `free`; `AccountRepository.updatePlan`.
- Auth: the webhook has no signed-in user, so web looks up an owner of the account (`account_member.role = 'owner'`) and mints the usual service token for that owner. No new token type or filter rule.
- `packages/api-contract` regenerated in the same PR.

## Data model

Flyway `V15__billing.sql`:

```sql
CREATE TABLE account_billing (
  account_id            uuid PRIMARY KEY REFERENCES account(id) ON DELETE CASCADE,
  stripe_customer_id    text NOT NULL UNIQUE,
  stripe_subscription_id text UNIQUE,
  plan_id               text,           -- plans.json id of the subscribed plan
  billing_interval      text CHECK (billing_interval IN ('month','year')),
  currency              text CHECK (currency IN ('chf','eur')),
  status                text,           -- Stripe subscription status
  current_period_end    timestamptz,
  cancel_at_period_end  boolean NOT NULL DEFAULT false,
  last_event_created    timestamptz,
  updated_at            timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE stripe_event (
  id          text PRIMARY KEY,         -- evt_…
  type        text NOT NULL,
  account_id  uuid REFERENCES account(id) ON DELETE SET NULL,
  received_at timestamptz NOT NULL DEFAULT now()
);
```

All reads filter by `account_id`. No card data is stored anywhere.

## Error handling and idempotency

- Webhook: bad signature → 400; core unreachable → 503 so Stripe retries (core cold start is covered by `core-fetch` retries up to 45 s).
- Duplicates: `stripe_event` primary key. Out of order: `last_event_created` guard, and the snapshot is always re-read from Stripe, so the latest state wins.
- Checkout double-click: Stripe idempotency key `checkout:<account>:<lookupKey>:<minute>`.
- Unknown lookup key in an event → 200 with a logged error (never retry-loop), alert via Sentry.
- Nightly reconcile (later task if needed): list active subscriptions and re-sync.

## Cost and limits

- Stripe fees ~2.9 % + CHF 0.30 per charge (PRD economics already include them). Stripe Tax: 0.5 % per transaction where tax is calculated.
- Prices are tax-exclusive (`tax_behavior=exclusive`): Swiss VAT is not charged while under CHF 100k turnover; EU OSS per the advisor (PRD legal). Switch to inclusive only if the advisor recommends it.
- Limits stay in `plans.json`; nothing in billing hard-codes a limit (FR-BIL-03).

## Go-live gates (REQ-25)

1. Terms of service, privacy policy, Impressum and cancellation policy pages exist in 4 languages, and their URLs are set in Stripe (Checkout terms consent, Portal).
2. VAT / EU OSS advice received; Stripe Tax registrations added accordingly.
3. Stripe account activated for live (business details, bank account) by the owner.
4. `scripts/stripe-catalog.sh --live` run; live webhook endpoint `https://geo-masterizer.com/api/stripe/webhook` created; `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET` set in Vercel production by the owner.
5. One real subscription and refund smoke test.

## Testing strategy

- Unit (web, Vitest): price and lookup-key helpers; pricing page renders every plan and limit from `plans.json` in 4 locales; JSON-LD offers.
- Unit (core, JUnit): effective-plan rules (grant › status › free); duplicate and out-of-order events; migration applies on Testcontainers Postgres.
- Contract: `packages/api-contract` regenerated; CI drift check.
- Integration (manual, test mode): `stripe listen --forward-to localhost:3000/api/stripe/webhook`, `stripe trigger checkout.session.completed`, test cards (success, 3DS, decline).
- Lighthouse CI: add `/en/pricing` and `/de/pricing`.
