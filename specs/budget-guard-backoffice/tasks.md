# budget-guard-backoffice — Tasks

🔑 = needs a live key or the owner's check.

- [x] T1 — `BudgetProperties`, `SpendRepository`, pure `BudgetPolicy`, `ForecastBudgetGuard` as the default `BudgetGuard` (free accounts paused above the limit, paid/beta never), `allowFreeTool()`; unit + Testcontainers tests. (REQ-1..REQ-10)
- [x] T2 — Core `GET /v1/ops/costs` (by provider, purpose, account, project; answers and cost per answer; forecast and level) behind an `ops` token scope; contract regenerated. (REQ-11, REQ-13)
- [ ] T3 — Web `/[locale]/ops/costs` for `OPS_EMAILS` only (404 otherwise), token carries the `ops` scope; i18n EN/DE/FR/ES. (REQ-12, REQ-13)
- [ ] T4 — Search caps per call per engine from configuration (`max_uses`/equivalent) with a test per adapter; check what each adapter already does first. (REQ-14)
- [ ] T5 — 🔑 Production check: set `BUDGET_*` only if the defaults are wrong, read the logged state after the first scans of the month, record spend vs forecast here. (REQ-8)
