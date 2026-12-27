# scan-engine — Tasks

One task ≈ one PR. Tasks marked 🔑 need a provider API key to verify against the real API (CI uses
recorded fixtures).

- [x] T1 — Flyway `V3__scan_engine.sql`: `prompt`, `prompt_version`, `scan`, `scan_unit`, `llm_call`,
      `llm_call_citation`; idempotency unique key, one-active-scan partial index. (REQ-1, REQ-2, REQ-12)
- [x] T2 — Prompts API: add/edit/delete/list within the plan's `prompts` limit; versions kept. (REQ-1, REQ-2)
- [x] T3 — `ProviderAdapter` interface, `ProviderConfig` (model, prices, limits from config), `CostCalculator`,
      `FakeAdapter`. (REQ-7, REQ-11, REQ-14; ADR-0007)
- [x] T4 — Queue + workers: SKIP LOCKED claim, leases, backoff, per-provider semaphores, circuit breaker.
      (REQ-9, REQ-10, REQ-11; ADR-0004)
- [x] T5 — `ScanPlanner` + `ScanFinalizer` + `ResponseCache` + `BudgetGuard` interface. (REQ-3..REQ-6, REQ-8, REQ-15, REQ-18)
      The response cache shipped with T4 (`CacheKey` + lookup and single-flight in `UnitExecutor`).
- [x] T6 — Scans API: start, list, detail with progress; contract regenerated. (REQ-16, REQ-17)
- [x] T7 — 🔑 `OpenAiAdapter` (Responses API + `web_search`, user location, max searches). (REQ-7, REQ-12)
- [x] T8 — 🔑 `GeminiAdapter` (Google Search grounding, search entry point stored). (REQ-7, REQ-12, REQ-13)
- [x] T9 — 🔑 `ClaudeAdapter` (web search tool, `max_uses`, user location). (REQ-7, REQ-12)
- [x] T10 — Weekly scheduler with advisory lock. (REQ-5)
- [x] T11 — OpenTelemetry spans per scan and per call; Langfuse export config. (NFR-10; ADR-0012)
- [ ] T12 — `providerSmoke` gradle task: one real prompt per engine, prints answer/citations/cost. 🔑
      Task in place (2026-12-16): `OPENAI_API_KEY=… GEMINI_API_KEY=… ANTHROPIC_API_KEY=… ./gradlew :core:providerSmoke`
      (`-Pengines=claude` for one). Open until the owner runs it with live keys and records the cost here.
- [x] T13 — Web project page: prompts list/add/delete by topic, "Scan now" with localized refusals, scan
      progress per engine (auto-refresh while active) in EN/DE/FR/ES. Answers stay in `dashboard`. (REQ-1, REQ-2, REQ-16, REQ-17)
- [x] T14 — Scan repair: `V14__scan_repair.sql`, `ScanRepairer` (automatic sweep every 10 min + `POST /v1/scans/{id}/retry`), re-analysis without double cost; contract regenerated. (REQ-19, REQ-20, REQ-21)
- [x] T15 — Web: a finished scan with failures shows its results with a note ("N answers missing, retried automatically") and a "Retry failed answers" button, in EN/DE/FR/ES. (REQ-20)
- [x] T16 — Out-of-credit answers: `V18__scan_unit_fail_kind.sql`, `ProviderException.outOfCredit`, repair on proof of credit or a daily probe,
      `ScanView.retry`; web notes worded by it in EN/DE/FR/ES; contract regenerated. (REQ-22)
- [x] T17 — Web: "Scan now" in the header of every project view, with the date of the next automatic scan or the plan's limit, in EN/DE/FR/ES. (REQ-23)
- [x] T18 — Key prompts: `keyPrompts` in `plans.json`, `V22__key_prompts.sql`, `key` on the prompts API within the plan's limit; contract regenerated. (REQ-24)
- [x] T19 — Key runs: `scan.scope`, the scheduler's mid-week run, and key runs kept out of score, recommendations and emails. (REQ-25, REQ-26)
- [ ] T20 — Web: mark key prompts in the prompt list and count key-run answers per prompt, in EN/DE/FR/ES. (REQ-24, REQ-27)
