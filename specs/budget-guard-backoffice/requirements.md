# Budget guard and cost backoffice — Requirements

Traces to: FR-OPS-01, FR-OPS-02, FR-OPS-03, NFR-04, NFR-10, PRD "Modelo económico" (regla del guardián de presupuesto)

## User stories

- As the owner of GEOMASTER, I want the month's loss to stay at or below CHF 400 whatever the free funnel does, so that the product never costs more than I decided to spend on it.
- As the owner, I want paying customers (and closed-beta invitees) to keep their scans even when the free funnel is paused, so that nobody who pays notices the guard.
- As the owner, I want an internal page with the real cost per answer, project, account and provider, so that I can check the CHF 0.05 per answer assumption and spot a runaway account.

## Acceptance criteria (EARS)

### Spend and forecast

- REQ-1: THE SYSTEM SHALL compute the month-to-date provider spend in CHF from the recorded real cost of every provider call: scan answers (`llm_call`), extraction (`answer_extraction`), onboarding (`onboarding_llm_call`), recommendation writing (`recommendation_llm_call`), embeddings (`rag_embedding_call`) and artifacts (`artifact`). The month is the calendar month in UTC.
- REQ-2: THE SYSTEM SHALL compute the month's paid revenue from every account whose subscription status is `active` or `trialing`, at the plan's `priceChfMonthly` from `packages/plans/plans.json` multiplied by a configured revenue factor (default 0.6, the early-bird price, a lower bound for monthly, annual and discounted subscriptions).
- REQ-3: THE SYSTEM SHALL forecast the month-end loss as fixed costs + month-to-date spend extrapolated linearly to the end of the month − paid revenue, with the elapsed time counted as at least one day.
- REQ-4: THE SYSTEM SHALL read the loss limit (default CHF 400), the fixed costs (default CHF 100), the revenue factor and the free-tool threshold (default 0.8 of the limit) from configuration, never from code.

### Guard

- REQ-5: WHILE the forecast loss is at or above the free-tool threshold, THE SYSTEM SHALL refuse new free-tool checks with reason `free_tool_paused`.
- REQ-6: WHILE the forecast loss is above the loss limit, THE SYSTEM SHALL also refuse new scans of accounts on the `free` plan with reason `free_scans_paused`, and SHALL defer RAG indexing, skip recommendation writing (template text is kept) and refuse artifacts for those accounts.
- REQ-7: THE SYSTEM SHALL never refuse a scan, recommendation writing, indexing or artifact of an account whose plan is not `free` (paid, `beta`, `enterprise`) because of the budget.
- REQ-8: WHEN the guard state changes level, THE SYSTEM SHALL log it once with the spend, revenue and forecast that caused it.
- REQ-9: THE SYSTEM SHALL recompute the guard state at most once per minute and reuse it in between; IF the spend query fails, THEN THE SYSTEM SHALL keep the last state, or allow when it has none, and log the error.
- REQ-10: WHERE `geomaster.budget.enabled` is false, THE SYSTEM SHALL allow everything.

### Backoffice

- REQ-11: THE SYSTEM SHALL expose an operator-only API with the month's spend by provider and by purpose, the forecast and guard level, and the top accounts and projects by spend with answers and cost per answer.
- REQ-12: THE SYSTEM SHALL show that data on an internal web page reachable only by operator emails from configuration; anyone else gets 404.
- REQ-13: THE SYSTEM SHALL show the cost per answer against the CHF 0.05 target and flag it when above.

### Hard limits

- REQ-14: THE SYSTEM SHALL cap web searches per provider call by configuration for every engine that supports a cap, and record the searches made (FR-OPS-03; answers per plan are already capped by `plans.json` prompts × engines × languages).

## Out of scope

- The free tool itself (`free-tool` spec); this spec only provides `allowFreeTool()` for it.
- Alerts by email on cost deviation (`notifications`).
- Invoice-level revenue from Stripe (real amounts after coupons and tax); the revenue factor is the conservative stand-in.
