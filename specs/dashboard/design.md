# dashboard — Design

Implements: REQ-1..REQ-21  ·  Constrained by: ADR-0002, ADR-0003, ADR-0016, ADR-0017, ADR-0019

## Overview

```
apps/web  /[locale]/projects/[id]                (Overview)
          /[locale]/projects/[id]/prompts         (Prompts)
          /[locale]/projects/[id]/competitors     (Competitors)
          /[locale]/projects/[id]/cited-pages     (Cited pages)
          /[locale]/projects/[id]/answers         (answer list, opened from any number)
              │ coreFor(session) → typed client from @geomaster/api-contract
              ▼
apps/core GET /v1/projects/{id}/score              (geo-score T4)
          GET /v1/projects/{id}/score/history      (geo-score T5)
          GET /v1/projects/{id}/answers            (this spec T1)
          GET /v1/projects/{id}/score/prompts      (this spec T4)
          GET /v1/projects/{id}/score/competitors  (this spec T6)
          GET /v1/projects/{id}/citations          (this spec T8)
```

Core reuses `geo-score`'s `AnswerFactRepository`, `WindowLoader` and `ScoreCalculator` for every
rate, so all views agree with the Overview. Web stays a renderer: no statistics in TypeScript beyond
display rounding.

## Components and interfaces

### Core (package `com.geomaster.core.dashboard`)

- **`AnswersController`** `GET /v1/projects/{projectId}/answers`
  - Query: `scanId?`, `engine?`, `locale?`, `topic?`, `promptId?`, `mentioned?` (bool), `brandId?`,
    `cursor?`, `limit?` (1–100, default 20).
  - Without `scanId` the scans are the window of the project's latest analysed scan (`WindowLoader`,
    the same window the score summary reads); before any analysed scan the page is empty.
  - SQL: `scan_unit` (account-filtered, `done`) ⋈ `llm_call` ⋈ `prompt_version` (text asked)
    ⋈ `prompt` (topic), left join `answer_extraction` (status), then a second query for the page's
    `scan_mention` and `scan_citation` rows (no N+1). Keyset cursor on `(scan.created_at, unit.id)`
    descending (`created_at` is never null, so a running scan's done answers page too), opaque
    base64url; extraction status is the one for the scan's extractor version (`pending` when none).
  - `searchSuggestionsHtml`: set only when `engine = 'gemini'` and the column is not null (REQ-2);
    `searchSuggestionsMissing = engine = 'gemini' AND search_count > 0 AND html IS NULL` (REQ-3).
  - `AnswerView { unitId, scanId, promptId, promptText, topic, engine, model, modelVersion, locale,
    sample, answerText, answeredAt, cacheHit, extraction: done|failed|pending,
    mentions: [{ brandId?, name, kind: own|competitor|untracked, position, sentiment, recommended,
    evidence }], citations: [{ url, title?, domain, kind: own|competitor|third_party }], searchSuggestionsHtml?,
    searchSuggestionsMissing }`; `AnswerPage { items, nextCursor? }`.
  - `GET /v1/projects/{projectId}/answers/{unitId}` returns one `AnswerView` (deep links).
- **`PromptsViewController`** `GET /v1/projects/{projectId}/score/prompts?engine=&locale=&topic=` →
  `{ topics: [{ topic, presence: Estimate, sentiment: { positive, neutral, negative } }],
  prompts: [{ promptId, text, locale, topic, engines: [{ engine, answers, hits,
  topBrand?: { brandId?, name } }] }] }`.
- **`CompetitorsViewController`** `GET /v1/projects/{projectId}/score/competitors?engine=&locale=&topic=`
  → `{ brands: [{ brandId, name, kind, mentionRate: Estimate, meanPosition?, share: Estimate,
  byEngine: [{ engine, mentionRate, meanPosition?, share }], byLocale: [...] }] }`.
- **`CitationsViewController`** `GET /v1/projects/{projectId}/citations?engine=&locale=&topic=&class=`
  → `{ domains: [{ domain, class, brandId?, answers, engines[], urls: [{ url, title?, answers }] }] }`
  (top 50 domains, top 10 URLs each).
- `Estimate` is the `geo-score` record (`value?, low?, high?, n, sufficient`).

### Web (`apps/web`)

| Endpoint field | Component | Where |
| --- | --- | --- |
| `score.score` | `RangeStat` (104 px numeral, CI strip) / `InsufficientData` | Overview outlook card, left |
| `history.points`, `markers`, `projection` | `Outlook` (`OutlookPoint.label` = localized scan date; `OutlookMarker.label` from `changes`) | Overview outlook card, right |
| `score.axes[]` | `WhiskerRow` + `WhiskerScale` | Overview, "Five axes" |
| `score.engines[]` | `DotMatrix` + presence `WhiskerRow` | Overview, "By engine" |
| `score.shareOfVoice[]` | `ShareBars` (`you`, then `rival-1..3`, rest `neutral`) | Overview, Competitors |
| `prompts.topics[]` | `WhiskerRow` per topic + sentiment text | Prompts |
| `competitors.brands[].byEngine/byLocale` | `WhiskerRow`s in a table that scrolls in its own container | Competitors |
| `citations.domains[]` | `ShareBars` (answers) + URL list | Cited pages |
| `AnswerView.searchSuggestionsHtml` | `SearchSuggestions` (sandboxed iframe, unchanged) | Answer list |
| active scan (`/scans`) | `ScanStrip` | All views |

- **Filters**: a client `FilterBar` (engine segmented control, language/topic/period selects)
  writes `searchParams`; pages are server components that read them and pass them to core.
  Period maps to the history `from` date (4, 12, 26 weeks, all within the plan).
- **Overview page**: `Promise.all` for project, score, history and scans; outlook card in a
  Suspense boundary so the rail and filter bar paint first. The existing prompts list and "Scan now"
  move to the Prompts view (prompt management stays there).
- **Answer list**: server-rendered page with filters from the link that opened it, cursor "load
  more", answer text as plain text with mention spans (`<mark>` with brand label, not colour only),
  citations as links (`rel="noopener nofollow"`), `SearchSuggestions` directly under every Gemini
  answer that has it; `searchSuggestionsMissing` shows a neutral note.
- **Drill-down links** (REQ-17): every `RangeStat`, `WhiskerRow`, `DotMatrix` and `ShareBars`
  row is wrapped in a link to `/answers` with the matching filters (`engine`, `locale`, `topic`,
  `mentioned`, `brandId`).
- **i18n**: new namespaces `Overview`, `PromptsView`, `CompetitorsView`, `CitedPages`, `Answers`,
  `Filters` in `packages/i18n` (EN, DE, FR, ES).

## Data model

No schema change. Reads `scan_unit`, `llm_call` (including `search_suggestions_html`, V3),
`prompt_version`, `prompt`, `answer_extraction`, `scan_mention`, `scan_citation`, `brand` and the
`geo-score` snapshot tables. If `EXPLAIN` shows a sequential scan on citations by scan, T8 adds
`CREATE INDEX ON scan_citation (scan_id, domain)` in a Flyway migration.

## Error handling and idempotency

- All endpoints are read-only and account-scoped; unknown filter values, a bad cursor or a limit
  outside 1–100 → 422 with the field (like every other core endpoint); another account's ids → 404.
- Web treats core 5xx with the existing `core-fetch` retry (stopped Fly machine) and then shows the
  localized load error; a missing history does not hide the score card.
- Provider HTML never reaches the page DOM: answer text is escaped by React; search suggestions
  render only inside the sandboxed iframe of `SearchSuggestions`.

## Cost and limits

- No model calls. Answer pages are bounded by `limit ≤ 100`; citations by the top-N caps.
- Plan limits read from `plans.json` only (history length via `geo-score`).

## Testing strategy (tests, evals, Lighthouse where relevant)

- **Core integration** (Testcontainers): pagination and cursor stability; filters; Gemini answer
  with and without suggestions (REQ-2, REQ-3); OpenAI/Claude answers never carry the field;
  account isolation on every endpoint; sufficiency rule on prompts/competitors views; rates agree
  with the score summary on the same window.
- **Web unit** (Vitest): mapping functions from API views to component props (series order,
  insufficient handling, marker labels, filter ↔ searchParams).
- **Web e2e** (Playwright against a seeded core): Overview first viewport shows numeral, range and
  plume; drill-down from a dot matrix to answers; a Gemini answer shows its search suggestions;
  axe check with no serious violations in both themes.
- **Lighthouse**: not required (signed-in pages); the `/design` gallery remains the visual check.
