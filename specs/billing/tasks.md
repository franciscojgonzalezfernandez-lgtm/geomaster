# Billing and pricing — Tasks

- [x] T1 — Billing spec: requirements, design, tasks (all REQ)
- [ ] T2 — `plans.json` billing block (EUR, annual, early-bird) + TS helpers and tests (REQ-2..4, REQ-24)
- [ ] T3 — `scripts/stripe-catalog.sh`: products, prices with lookup keys, early-bird coupon and code, portal configuration; run in the test sandbox (REQ-10, REQ-20, REQ-24)
- [ ] T4 — Public pricing page in EN/DE/FR/ES with interval and currency switch, comparison table, JSON-LD offers, nav, sitemap, llms.txt, Lighthouse URLs (REQ-1..7)
- [ ] T5 — Core: `V15__billing.sql`, `BillingService` (effective plan, idempotency), `PUT /v1/billing/subscription` + `GET /v1/billing`, system token scope, api-contract (REQ-14..18)
- [ ] T6 — Web: Stripe client, checkout route, signed-out → sign-in → checkout flow (REQ-7..12, REQ-22, REQ-23)
- [ ] T7 — Web: webhook route forwarding to core (REQ-13..16)
- [ ] T8 — Web: billing settings page, Customer Portal route, past-due banner, Premium booking link (REQ-19..22, REQ-26)
- [ ] T9 — Legal pages: terms, privacy, Impressum, cancellation policy in 4 languages, drafted for the owner's review (REQ-25)
- [ ] T10 — Go live: live catalog, live webhook, Vercel production keys (owner), smoke test (REQ-25)
