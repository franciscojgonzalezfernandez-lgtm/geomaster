# budget-guard-backoffice — Tasks

🔑 = needs a live key or the owner's check.

- [x] T1 — `BudgetProperties`, `SpendRepository`, pure `BudgetPolicy`, `ForecastBudgetGuard` as the default `BudgetGuard` (free accounts paused above the limit, paid/beta never), `allowFreeTool()`; unit + Testcontainers tests. (REQ-1..REQ-10)
- [x] T2 — Core `GET /v1/ops/costs` (by provider, purpose, account, project; answers and cost per answer; forecast and level) behind an `ops` token scope; contract regenerated. (REQ-11, REQ-13)
- [x] T3 — Web `/[locale]/ops/costs` for `OPS_EMAILS` only (404 otherwise), token carries the `ops` scope; i18n EN/DE/FR/ES. (REQ-12, REQ-13)
- [x] T4 — Search caps per call per engine from configuration (`max_uses`/equivalent) with a test per adapter; check what each adapter already does first. (REQ-14)
  - Checked 2026-12-21: already in place from scan-engine. `geomaster.providers.engines.<engine>.max-searches` (default 2) reaches `AnswerRequest.maxSearches`; OpenAI sends `max_tool_calls` (`OpenAiAdapterTest`), Claude sends `web_search` `max_uses` (`ClaudeEngineTest`). Gemini grounding has no per-call cap, so none is sent (`GeminiAdapterTest.requestEnablesGoogleSearchGroundingOnly`); the plan's answer limits and the guard bound it. Every call records `search_count` and `search_queries` in `llm_call` (Gemini: `webSearchQueries`, a lower bound of the bill).
- [ ] T5 — 🔑 Production check: set `BUDGET_*` only if the defaults are wrong, read the logged state after the first scans of the month, record spend vs forecast here. (REQ-8)
