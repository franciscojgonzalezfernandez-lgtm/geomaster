# recommendations — Requirements

Traces to: FR-REC-01..FR-REC-06, FR-DSH-01 (opportunities), NFR-01, NFR-04, NFR-07, NFR-08, NFR-12, NFR-13; `geo-score` REQ-15 (projection).

The measure → **recommend** → generate → verify loop. After each analysed scan the system turns the
measured gaps into a short, prioritised list of actions, each backed by literal evidence from the
answers, with a point range it could add to the GEO Score. When the user marks an action done, the
next scan measures whether its affected prompts moved. Artifacts generated from a recommendation
belong to the `artifacts` spec; this spec only stores what they need.

## Definitions

- **Candidate**: a gap found by deterministic rules over the score window (no model call): its type,
  target (domain, competitor, topic, language, engine), affected prompts and the answers that show it.
- **Recommendation**: a candidate the user sees, with text written by the recommendation agent and
  numbers computed by core. Identified by its **key** (type + target), so the same gap seen in the
  next scan updates the open recommendation instead of creating a new one.
- **Affected answers**: the window's answers with data for the affected prompts × engines × languages.
- **Point range**: the GEO Score points the action could add, low–high, computed from the affected
  answers and the axis weights; never a single number.

## User stories

- As an SME owner, I want a few concrete actions after each scan so that I know what to do next.
- As an in-house marketer, I want each action to show the answers and sources behind it so that I can trust it and brief my team.
- As a consultant, I want to mark actions done and see whether the next scan moved the affected prompts so that I can prove impact to my client.
- As a Free user, I want my three most valuable actions so that I see what the paid loop offers.

## Acceptance criteria (EARS)

### Candidates (FR-REC-02)
- REQ-1: WHEN a scan is analysed, THE SYSTEM SHALL compute candidates over its score window for these types: `enter_cited_sources`, `close_competitor_gap`, `create_faq`, `comparison_content`, `amplify_positive`, `increase_prominence`, `increase_visibility`, `quote_block`, `track_emerging_competitor`, `technical`.
- REQ-2: THE SYSTEM SHALL build each candidate only from stored facts (answers with data, mentions, citations, scores), with its affected prompts, engines and languages, and at least one supporting answer.
- REQ-3: THE SYSTEM SHALL compute each candidate's point range from its affected answers and the `geo-score` axis weights, as low–high rounded to 0.5, and SHALL never show a single ceiling.
- REQ-4: THE SYSTEM SHALL rank candidates by priority = midpoint of the point range × confidence, and derive impact (from the range), effort (from the type) and confidence (from the number of affected answers and their agreement across engines) as `low`, `medium` or `high`.
- REQ-5: IF the window has fewer answers with data than the sufficiency threshold (30), THEN THE SYSTEM SHALL create no recommendations for that scan and SHALL say why.

### Writing (FR-REC-01, FR-REC-05)
- REQ-6: WHEN candidates exist, THE SYSTEM SHALL make one structured call to the recommendation agent per scan, through `ProviderAdapter`, to write for each of the top candidates: an actionable title, "why it matters", "start here" and assumptions, in the account owner's interface language, referring to the measurement language it affects.
- REQ-7: THE SYSTEM SHALL pass the agent only the candidate facts and excerpts of the supporting answers, and SHALL accept each evidence quote only if it appears verbatim in a supporting answer; a recommendation without an accepted quote SHALL use a stored excerpt instead.
- REQ-8: IF the agent call fails, is refused or returns invalid output, THEN THE SYSTEM SHALL still store the recommendations with templated text from `packages/i18n`, mark them `text_source = template`, and record the failure.
- REQ-9: WHEN a user reads a recommendation in an interface language it has no text for, THE SYSTEM SHALL translate the stored text once with a cheap model, cache it, and fall back to the stored language while the translation is pending.
- REQ-10: THE SYSTEM SHALL record every agent and translation call with provider, model, version, tokens and cost (NFR-04).

### Lifecycle and verification (FR-REC-03, FR-REC-04)
- REQ-11: THE SYSTEM SHALL keep each recommendation in one of `open`, `in_progress`, `done`, `verified`, `no_impact`, `dismissed`, with the number of analysed scans it has been open and the time of each change.
- REQ-12: WHEN a later scan yields a candidate with the key of an `open` or `in_progress` recommendation, THE SYSTEM SHALL update its numbers and evidence and increment its scan count instead of creating another.
- REQ-13: WHEN a user marks a recommendation `done`, THE SYSTEM SHALL store the baseline: own-brand presence (hits and answers) over its affected answers in the window at that moment.
- REQ-14: WHEN the first scan analysed after `done` has at least 10 affected answers, THE SYSTEM SHALL compare its affected presence with the baseline and set `verified` if the 95 % interval of the difference is above 0, else `no_impact`; with fewer answers it SHALL wait for up to 3 scans, pooling them, before deciding.
- REQ-15: THE SYSTEM SHALL show the before/after presence of the affected prompts with both intervals for every `verified` or `no_impact` recommendation.
- REQ-16: WHEN a recommendation is `dismissed`, THE SYSTEM SHALL not recreate it from the same key until the user restores it.

### Plans (FR-REC-06)
- REQ-17: THE SYSTEM SHALL cap the visible open recommendations per project by plan from `packages/plans/plans.json`: Free 3, Starter 10, Pro and Premium 25; and SHALL offer verification (REQ-13..REQ-15) only on paid plans.
- REQ-18: THE SYSTEM SHALL read every recommendation limit from `plans.json` (FR-BIL-03), never from code.

### Projection (geo-score REQ-15)
- REQ-19: THE SYSTEM SHALL supply the score history's `projection` as the sum of the point ranges of the project's `open` and `in_progress` recommendations, capped at 100 minus the current score, over 4 scans ahead.

### API and UI (FR-DSH-01, NFR-07, NFR-08)
- REQ-20: THE SYSTEM SHALL list a project's recommendations (filter by status, type, language, engine; ordered by priority) and return one with its evidence, affected prompts (with engine and the brand named first), cited domains, assumptions and verification, scoped by `account_id` (404 otherwise).
- REQ-21: THE SYSTEM SHALL let a user move a recommendation between statuses (`open` ↔ `in_progress` → `done`, any → `dismissed`, `dismissed` → `open`) and reject other transitions with 409.
- REQ-22: THE SYSTEM SHALL show recommendations in the project rail and the top 3 as "Opportunities" on the Overview, each with its `RangeBar`, priority, impact, effort, confidence, status control, and links from affected prompts to their answers.
- REQ-23: THE SYSTEM SHALL take every UI string from `packages/i18n` in EN, DE, FR and ES and meet WCAG 2.1 AA (status is text, not colour only).

### Cost and reliability (NFR-01, NFR-04)
- REQ-24: THE SYSTEM SHALL generate recommendations at most once per scan (idempotent by scan id), retry a failed run up to 3 times, and never block scan completion or the score.
- REQ-25: THE SYSTEM SHALL keep generation within CHF 0.25 per scan on average (one agent call, bounded input), and SHALL skip the agent call (REQ-8 text) when the budget guard pauses generation.

## Out of scope

- Generating artifacts from a recommendation (`artifacts` spec); this spec stores the type and evidence they need.
- RAG over the client's site content (FR-EXT-04, `artifacts`); candidates use scan facts only.
- `technical` candidates beyond a placeholder until `web-audit` supplies checks.
- Emerging-competitor detection from history (backlog); `track_emerging_competitor` uses untracked brands named in the current window only.
- Email notifications of new recommendations (`notifications`, launch).
