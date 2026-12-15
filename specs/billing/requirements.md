# Billing and pricing — Requirements

Traces to: FR-BIL-01, FR-BIL-02, FR-BIL-03, FR-BIL-04, FR-ACC-03, NFR-05, NFR-08, NFR-09, PRD "Planes y precios", PRD "Legal y cumplimiento"

## User stories

- As a visitor, I want a pricing page in my language that compares the plans so that I can pick one without talking to anyone.
- As an account owner, I want to subscribe, switch plan or interval, update my card and cancel by myself so that billing never needs a support email.
- As a Swiss customer I want to pay in CHF; as an EU customer I want to pay in EUR at the value of the CHF price, monthly or yearly.
- As one of the first 20 customers, I want the early-bird discount applied without hunting for a code.
- As the owner of GEOMASTER, I want plan changes in Stripe to reach the product reliably so that nobody keeps a paid plan they stopped paying for, or loses one they pay for.

## Acceptance criteria (EARS)

### Pricing page

- REQ-1: THE SYSTEM SHALL serve a public pricing page at `/{locale}/pricing` for EN, DE, FR and ES that lists every self-serve plan and the Enterprise plan, with every limit and price read from `packages/plans/plans.json`.
- REQ-2: THE SYSTEM SHALL let the visitor switch between monthly and annual billing (no client JavaScript needed); annual shows the yearly total and the months saved.
- REQ-3: THE SYSTEM SHALL set and show every price in CHF, in all languages, and say that checkout can charge the local currency.
- REQ-4: WHILE the early-bird offer is open, THE SYSTEM SHALL show the discounted price for its duration next to the regular price, and the number of months it lasts.
- REQ-5: THE SYSTEM SHALL publish JSON-LD `Product` + `Offer` nodes for each self-serve paid plan in CHF, hreflang alternates, and a canonical URL without query parameters.
- REQ-6: THE SYSTEM SHALL list the pricing page in the sitemap, `llms.txt`, the site header and the footer, and keep Lighthouse ≥ 90 in all four categories on mobile and desktop.
- REQ-7: WHEN a signed-out visitor picks a paid plan, THE SYSTEM SHALL send them to sign in and then straight to checkout for that plan and interval. WHEN they pick Free, THE SYSTEM SHALL send them to sign up. WHEN they pick Enterprise, THE SYSTEM SHALL open a contact email.

### Checkout

- REQ-8: WHEN an account owner picks a paid plan, THE SYSTEM SHALL open a Stripe Checkout session in subscription mode for the price with that plan and interval, in the interface language, reusing the account's Stripe customer if one exists.
- REQ-9: Checkout SHALL collect the billing address and tax ID, compute tax with Stripe Tax, and accept promotion codes.
- REQ-10: WHILE the early-bird coupon has redemptions left, THE SYSTEM SHALL apply it automatically at checkout (−40 % for 6 months, first 20 customers).
- REQ-11: IF the account already has an active subscription, THEN THE SYSTEM SHALL send the owner to the Customer Portal instead of creating a second subscription.
- REQ-12: WHEN checkout succeeds, THE SYSTEM SHALL return the owner to the billing page with a confirmation; WHEN it is cancelled, to the pricing page with nothing changed.
- REQ-30: WHEN the buyer is outside Switzerland, THE SYSTEM SHALL let Stripe charge the CHF price converted to the local currency at the current exchange rate (Adaptive Pricing), so GEOMASTER receives the CHF amount.

### Plan sync

- REQ-13: WHEN Stripe sends a subscription or checkout event, THE SYSTEM SHALL verify its signature and reject unsigned or wrongly signed requests with 400.
- REQ-14: WHEN a verified event concerns a subscription, THE SYSTEM SHALL read the current subscription from Stripe and store its status, plan, interval, currency, period end and cancel-at-period-end on the account, then set `account.plan_id`.
- REQ-15: WHILE the subscription status is `active`, `trialing` or `past_due`, THE SYSTEM SHALL keep the subscribed plan; WHEN it becomes `canceled`, `unpaid` or `incomplete_expired`, THE SYSTEM SHALL move the account to `free`.
- REQ-16: IF the same event arrives twice, or an older event arrives after a newer one, THEN THE SYSTEM SHALL leave the account unchanged.
- REQ-17: WHILE an operator plan grant (`PLAN_GRANTS`) exists for the owner's email, THE SYSTEM SHALL keep the granted plan, whatever the subscription says.
- REQ-18: WHEN an account moves to a plan with lower limits, THE SYSTEM SHALL keep existing projects, prompts and data and block only new items above the new limits.

### Self-service

- REQ-19: THE SYSTEM SHALL show the owner a billing page with the current plan, interval, status, renewal or end date, and a button that opens the Stripe Customer Portal.
- REQ-20: The Customer Portal SHALL let the owner switch between self-serve plans and intervals, update the payment method, see and download invoices, and cancel at period end.
- REQ-21: WHILE a subscription is `past_due`, THE SYSTEM SHALL show a banner in the app asking the owner to update the payment method.
- REQ-22: Only members with the `owner` role SHALL start checkout or open the portal.

- REQ-31: THE SYSTEM SHALL show on the billing page everything the plan includes, with how much of each limit the account uses, and mark features that are in the plan but not yet in the product as "coming soon".
- REQ-32: THE SYSTEM SHALL show the owner of a paid subscription the other self-serve plans and Free, with every limit that goes up or down compared with the current plan.
- REQ-33: WHEN the owner picks another plan, THE SYSTEM SHALL open the Stripe page that confirms that one change. A smaller plan or cancellation SHALL go first through a page that lists every loss.
- REQ-34: THE downgrade page SHALL list every limit that goes down, the ones that affect the account's current use first, what stays, and the date of the change. It SHALL offer keeping the plan and continuing side by side, and SHALL NOT claim a loss of something the product does not have or that core does not apply.
- REQ-35: WHILE a smaller plan or cancellation is scheduled, THE SYSTEM SHALL show it with its date and a way to undo it.

### Security and operations

- REQ-23: Stripe secret and webhook keys SHALL live only in server environment variables; test and live mode SHALL differ only by environment, never by code.
- REQ-24: The Stripe catalog (products, prices, coupon, promotion code, portal configuration) SHALL be created by an idempotent script from `plans.json`, the same for test and live mode.
- REQ-25: IF the terms of service, privacy policy or Impressum pages do not exist, THEN live-mode checkout SHALL NOT be enabled.
- REQ-27: THE SYSTEM SHALL accept only a live-mode Stripe key in Vercel production and only a test-mode key everywhere else; IF the key does not match, THEN billing SHALL stay off.
- REQ-28: A developer SHALL be able to test the whole payment flow locally in Stripe test mode with one script, without handling secrets by hand.
- REQ-29: IF an account has a subscription that would renew, THEN THE SYSTEM SHALL refuse to delete the account until the subscription is cancelled.
- REQ-36: WHILE the account is on Free and the project has a finished scan, THE SYSTEM SHALL show on the project Overview what the free scan measured and what each self-serve paid plan adds to it, every value read from `packages/plans/plans.json`, with one action per plan (checkout when payments are on, the pricing page otherwise). The first-scan step SHALL mark the scan as free on the Free plan (owner decision 2026-12-15).
- REQ-26 (FR-BIL-04): WHILE an account is on Premium, THE SYSTEM SHALL show a link to book the monthly 90-minute consulting session.

## Out of scope

- Enterprise invoicing and contracts (sold by hand, post-launch).
- Add-ons (prompt packs, extra languages, daily scans): backlog.
- Seat management UI beyond the seat limit (FR-ACC-03 has its own task).
- Proration rules beyond Stripe defaults.
- Usage-based billing.
