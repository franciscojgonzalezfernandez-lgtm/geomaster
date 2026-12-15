# Billing and pricing — Tasks

- [x] T1 — Billing spec: requirements, design, tasks (all REQ)
- [x] T2 — `plans.json` billing block (EUR, annual, early-bird) + TS helpers and tests (REQ-2..4, REQ-24)
- [x] T3 — `scripts/stripe-catalog.sh`: products, prices with lookup keys, early-bird coupon and code, portal configuration; run in the test sandbox (REQ-10, REQ-20, REQ-24)
- [x] T4 — Public pricing page in EN/DE/FR/ES with interval and currency switch, comparison table, JSON-LD offers, nav, sitemap, llms.txt, Lighthouse URLs (REQ-1..7)
- [x] T5 — Core: `V15__billing.sql`, `BillingService` (effective plan, idempotency), `PUT /v1/billing/subscription` + `GET /v1/billing`, owner-token auth, api-contract (REQ-14..18)
- [x] T6 — Web: Stripe client, checkout route, signed-out → sign-in → checkout flow (REQ-7..12, REQ-22, REQ-23)
- [x] T7 — Web: webhook route forwarding to core (REQ-13..16)
- [x] T8 — Web: billing settings page, Customer Portal route, past-due banner, Premium booking link (REQ-19..22, REQ-26)
- [x] T9 — Legal pages: terms, privacy, Impressum, cancellation policy in 4 languages, drafted for the owner's review (REQ-25)
- [ ] T10 — Go live: live catalog, live webhook, Vercel production keys (owner), smoke test (REQ-25)
- [x] T11 — Before live keys: key/environment guard, local payment testing script, webhook retries on any core rejection but 422, portal downgrades at period end, no deletion with a renewing subscription, legal texts match the product (REQ-16, REQ-20, REQ-25, REQ-27..29)
- [x] T12 — CHF-only prices, charged in the local currency at checkout (Adaptive Pricing); EUR prices archived; `scripts/set-stripe-live-keys.sh` for the owner (REQ-3, REQ-8, REQ-23, REQ-30)
- [x] T13 — Billing page shows what the plan offers and what is in use, plan cards, and a downgrade page that lists every loss before Stripe (REQ-31..35)
- [x] T14 — Upgrade showcase after the free scan: Overview shows, for Free accounts with a finished scan, what was
      measured and the paid plan cards of the billing page (`PlanOptions`, headless); "Free" badge on the first-scan step;
      EN/DE/FR/ES. (REQ-36)
