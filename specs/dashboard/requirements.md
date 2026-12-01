# dashboard — Requirements

Traces to: FR-DSH-01..05, FR-SCN-07, PRD "Metodología de medición" (transparency: every number links to the literal answers), NFR-01, NFR-07, NFR-08, NFR-13
Constrained by: ADR-0002 (web Next.js, i18n), ADR-0003 (core never renders HTML), ADR-0016 (OpenAPI contract), ADR-0017 (Better Auth), ADR-0019 (merge on green CI)
Depends on: `geo-score` (score summary and history endpoints), `extraction-analysis` (mentions, citations), `web-design` (Prognose components)
Phase: B

The project pages today show prompts and scan progress only. This spec makes them show real
results in the Prognose components: the Overview (score, range, axes, engines, share of voice,
outlook), the Prompts, Competitors and Cited pages views, and the literal answers behind every
number, including Google Search Suggestions for grounded Gemini answers. Core adds the read endpoints
the score summary does not cover; web wires every endpoint to the existing components in
`apps/web/src/components/ui/`.

## User stories

- As an SME owner, I want the Overview's first screen to show my GEO Score with its range and the outlook plume so that I know at a glance where I stand and where I am heading.
- As a marketing lead, I want to filter every view by engine, language, topic and period so that I report per market.
- As a user, I want to open the literal answers behind any number so that I trust it.
- As a marketing lead, I want to see each prompt's answers per engine, how competitors compare per engine and language, and which pages the AIs cite so that I know what content to create.
- As the owner, I want Gemini grounded answers always shown with Google's Search Suggestions so that we comply with Google's terms.

## Acceptance criteria (EARS)

### Core read endpoints
- REQ-1: WHEN a user lists a project's answers, THE SYSTEM SHALL return a cursor-paginated list (default 20, max 100), newest scan first, filterable by scan (default: the latest snapshot's window), engine, language, topic, prompt and whether the own brand is mentioned, each item with: unit id, scan id, prompt id, the prompt text as asked (its version), topic, engine, model and model version, language, sample, answer text, answer date, cache hit flag, extraction status, resolved mentions (brand id or untracked, name, position, sentiment, recommended, evidence) and citations (URL, title, domain, class).
- REQ-2: WHEN an answer in REQ-1 comes from Gemini and its `llm_call.search_suggestions_html` is not null, THE SYSTEM SHALL include it as `searchSuggestionsHtml`; for other engines the field SHALL be absent (FR-SCN-07).
- REQ-3: IF a Gemini answer used search (`search_count > 0`) but has no stored search suggestions, THEN THE SYSTEM SHALL still return the answer, flag `searchSuggestionsMissing`, and log a warning with the `llm_call` id.
- REQ-4: WHEN a user reads the prompts view, THE SYSTEM SHALL return, for the latest window and the filters: per topic, answers, presence with interval and the sentiment split of own-brand mentions; per prompt, per engine, answers, hits and the brand named first most often.
- REQ-5: WHEN a user reads the competitors view, THE SYSTEM SHALL return, for every tracked brand, mention rate with interval, mean position among answers that name it, and share of voice with interval, overall and broken down by engine and by language.
- REQ-6: WHEN a user reads the cited pages view, THE SYSTEM SHALL return cited domains and URLs with their class (own, competitor, third party), the number of answers citing each, and the engines citing it, ordered by answers, for the latest window and the filters.
- REQ-7: THE SYSTEM SHALL apply the `geo-score` sufficiency rule (fewer than 30 answers → no estimate, only `n` and the threshold) to every rate these endpoints return.
- REQ-8: THE SYSTEM SHALL scope every endpoint by `account_id` (404 for another account's project, scan or answer) and SHALL regenerate `packages/api-contract` in the same PR as each endpoint (ADR-0016).

### Web: Overview (FR-DSH-01)
- REQ-9: WHEN a user opens a project with an analysed scan, THE SYSTEM SHALL show in the first viewport the GEO Score numeral with its 95 % range (`RangeStat`) and the outlook plume (`Outlook`) with its version markers and, when present, the projection.
- REQ-10: THE SYSTEM SHALL show the five axes as `WhiskerRow`s on one `WhiskerScale`, with weights; the technical axis SHALL say "pending audit" while its status is `pending`.
- REQ-11: THE SYSTEM SHALL show each engine's answers as a `DotMatrix` (answers, hits) with the presence range, and share of voice per brand as `ShareBars` with the own brand in the `you` series.
- REQ-12: IF a figure is insufficient, THEN THE SYSTEM SHALL show `InsufficientData` with the count and the threshold instead of a number.
- REQ-13: WHEN the project has no analysed scan, THE SYSTEM SHALL show an empty state that leads to "Scan now" (or the live `ScanStrip` when a scan runs) instead of empty charts.
- REQ-14: WHEN the window contains a partial scan or answers without data, THE SYSTEM SHALL say so next to the score with the counts.

### Web: views, filters, answers
- REQ-15: THE SYSTEM SHALL offer engine, language, topic and period filters on every result view, kept in the URL so that a filtered view can be shared and reloaded (FR-DSH-05); period applies to the outlook, the others to every figure.
- REQ-16: THE SYSTEM SHALL provide Prompts (FR-DSH-02), Competitors (FR-DSH-03) and Cited pages (FR-DSH-04) views in the project rail, built from REQ-4..REQ-6 with the same components.
- REQ-17: WHEN a user activates a number, dot matrix or bar, THE SYSTEM SHALL open the answers behind it (REQ-1 with the matching filters), showing the answer text with the brand mentions highlighted.
- REQ-18: WHEN the UI shows a Gemini answer with `searchSuggestionsHtml`, THE SYSTEM SHALL render it with `SearchSuggestions` next to the answer, never restyled, never omitted (FR-SCN-07).
- REQ-19: THE SYSTEM SHALL render answer text as plain text (no HTML from the provider other than the sandboxed search suggestions).
- REQ-20: THE SYSTEM SHALL take every new string from `packages/i18n` in EN, DE, FR and ES and format numbers and dates per locale (NFR-08), and SHALL meet WCAG 2.1 AA: every chart has a text equivalent (NFR-07).
- REQ-21: THE SYSTEM SHALL render the Overview in under 2 s p95 (NFR-01), fetching the summary, history and scans in parallel and streaming the page with Suspense.

## Out of scope
- Opportunities and the top action on the Overview (FR-DSH-01 "oportunidades"): `recommendations`.
- Projection values: `recommendations` (the field is wired and hidden while null).
- Free-plan trend hiding (FR-DSH-06, launch phase).
- Exports, alerts and per-user saved views.
- Editing prompts or brands from these views (existing project page and brands editor stay).
