# dashboard — Tasks

One task ≈ one PR, < 400 changed lines. Core tasks after `geo-score` T2 (fact repository); web
tasks after the core endpoint they read. No task needs a provider API key.

- [x] T1 — Core `GET /v1/projects/{projectId}/answers` (+ `/answers/{unitId}`): filters, keyset
      cursor, mentions and citations, `searchSuggestionsHtml` for Gemini, `searchSuggestionsMissing`;
      contract regenerated. (REQ-1..REQ-3, REQ-8)
- [x] T2 — Web Overview, outlook card: `RangeStat` + `Outlook` from `geo-score` summary and
      history, empty state with "Scan now" / `ScanStrip`, partial-scan note; prompts list moves to a
      Prompts route stub. Needs `geo-score` T4, T5. (REQ-9, REQ-12..REQ-14, REQ-20, REQ-21)
- [ ] T3 — Web Overview, axes, engines and share of voice: `WhiskerRow`s, `DotMatrix`es,
      `ShareBars`, `FilterBar` with engine/language/topic/period in the URL. (REQ-10..REQ-12, REQ-15, REQ-20)
- [ ] T4 — Core `GET /v1/projects/{projectId}/score/prompts`; contract regenerated. (REQ-4, REQ-7, REQ-8)
- [ ] T5 — Web answer list `/answers`: filters from the link, load more, mention highlights,
      citations, `SearchSuggestions` under Gemini answers; drill-down links from every Overview
      figure. (REQ-17..REQ-20)
- [ ] T6 — Core `GET /v1/projects/{projectId}/score/competitors`; contract regenerated. (REQ-5, REQ-7, REQ-8)
- [ ] T7 — Web Prompts and Competitors views in the rail. (REQ-15, REQ-16, REQ-20)
- [ ] T8 — Core `GET /v1/projects/{projectId}/citations` (+ index if needed); contract regenerated. (REQ-6, REQ-8)
- [ ] T9 — Web Cited pages view. (REQ-15, REQ-16, REQ-20)
- [ ] T10 — Playwright e2e + axe on the seeded Overview, drill-down and a Gemini answer with
      suggestions. (REQ-9, REQ-17, REQ-18, REQ-20)
