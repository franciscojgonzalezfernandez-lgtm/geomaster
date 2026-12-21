# Budget guard and cost backoffice — Design

Implements: REQ-1..REQ-14  ·  Constrained by: ADR-0004, ADR-0007, ADR-0010, ADR-0012

## Overview

`apps/core` already asks a `BudgetGuard` before every scan, recommendation writing, page indexing and artifact; until now the bean was `AllowAllBudgetGuard`. This spec replaces it with `ForecastBudgetGuard`, which turns month-to-date spend into a forecast of the month's loss and maps it to a level:

| Level | Condition | Effect |
| --- | --- | --- |
| `normal` | forecast loss < threshold × limit | everything allowed |
| `free_tool_paused` | forecast loss ≥ threshold × limit | free tool refused |
| `free_paused` | forecast loss > limit | free tool + everything of `free` accounts refused |

Paid, `beta` and `enterprise` accounts are never refused (REQ-7). The rule is the PRD's: free-funnel spend ≤ CHF 400 + paid margin − fixed costs, which is the same as forecast loss ≤ CHF 400.

## Components and interfaces

- `BudgetProperties` (`geomaster.budget.*`): `enabled`, `monthly-loss-limit-chf`, `fixed-costs-chf`, `revenue-factor`, `free-tool-threshold`, `refresh` (default 1 minute).
- `SpendRepository` (JDBC): `monthSpend(from, to)` sums `cost_chf` of the six cost tables (global, not per account: the cache in `llm_call` is shared, so this is what the providers bill); `paidRevenue(plans, factor)` reads `account_billing`.
- `BudgetPolicy` (pure): `(spend, revenue, monthStart, now, nextMonthStart, properties) → BudgetState { spendChf, revenueChf, forecastSpendChf, forecastLossChf, level }`.
- `ForecastBudgetGuard implements BudgetGuard`: caches the `BudgetState` for `refresh`; reads `account.plan_id` for the account-scoped checks; logs level changes (REQ-8); on a query error keeps the last state (REQ-9).
- `BudgetGuard.allowFreeTool()` (default allow), for the `free-tool` spec.
- Backoffice: `GET /v1/ops/costs?month=YYYY-MM` in core, guarded by an `ops` scope in the service token, which web adds only for emails in `OPS_EMAILS`; page `/[locale]/ops/costs` in web. Core answers 404 to a token without the scope; web renders Next's not-found page for any other signed-in user (inside the Suspense boundary, so under `cacheComponents` the HTTP status is already 200 and Next adds `noindex`; no cost data is fetched or shown).

## Data model

No new table for T1–T2: spend is read from the existing cost columns. Indexes on `created_at` exist for the per-account call tables; `llm_call (engine, created_at)` serves the scan share. `answer_extraction` and `artifact` are filtered on `finished_at`/`created_at`; their volume is small in beta. A monthly snapshot table can be added if the query gets slow (measure first).

## Error handling and idempotency

The guard only reads. A failed spend query never blocks paid work and never blocks anything when no state exists yet (fail open, logged): the provider-side caps and plan limits still hold.

## Cost and limits

The guard costs one aggregate query per minute at most. Revenue is a lower bound (factor 0.6 ≤ annual 10/12 ≤ monthly 1), so the guard errs towards pausing the free funnel, never towards overspending.

## Testing strategy

- `BudgetPolicyTest` (unit): forecast arithmetic, levels and thresholds, start-of-month floor.
- `ForecastBudgetGuardTest` (unit, fake spend source and clock): free refused only at `free_paused`, paid/beta never, caching, fail-open, disabled flag.
- `SpendRepositoryTest` (Testcontainers): every cost table counted, other months excluded, revenue from active/trialing only.
