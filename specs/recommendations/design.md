# recommendations — Design

Implements: REQ-1..REQ-25  ·  Constrained by: ADR-0004 (job queue), ADR-0005 (Flyway), ADR-0007 (ProviderAdapter), ADR-0010 (plan limits), ADR-0012 (observability), ADR-0016 (API contract)

## Overview

```
extraction poller sweep ─▶ ScoreSnapshotJob (existing) ─▶ RecommendationJob.runPending()
                                                           per analysed scan without a run (SKIP LOCKED):
                                                           1. window facts (AnswerFactRepository, prompts/competitors/citations views)
                                                           2. CandidateDetector: rules → candidates (no model)            REQ-1..REQ-5
                                                           3. PointRange + Ranker: ranges, impact/effort/confidence       REQ-3, REQ-4
                                                           4. merge by key with open recommendations                      REQ-12, REQ-16
                                                           5. RecommendationWriter: 1 Claude call for the top N           REQ-6..REQ-8
                                                              (fallback: i18n templates)
                                                           6. Verifier: decide `done` recommendations                     REQ-13..REQ-15
                                                           7. store run + llm call cost                                   REQ-10, REQ-24
web ── GET /v1/projects/{id}/recommendations[/{recId}] ── PATCH …/{recId} {status} ──▶ RecommendationsController
score history ◀── projection from open recommendations (REQ-19)
```

Why rules first and a model second: the numbers that drive priority (affected answers, ranges,
verification) must be reproducible and cheap (NFR-13), and the evidence must be literal. The model
adds what rules write badly: a specific title, why it matters for this brand, and the first concrete
step, in the user's language. One call per scan keeps cost near CHF 0.05–0.15 (REQ-25).

## Components and interfaces

### Core (`com.geomaster.core.recommendations`)

| Component | Role |
| --- | --- |
| `RecommendationProperties` | `geomaster.recommendations.*`: enabled, model (default `claude-sonnet-5-5`), translate-model (default `claude-haiku-5-5`), max-candidates (12), max-written (8), excerpt-chars (400), prices |
| `CandidateDetector` | Pure: window facts → `List<Candidate>` (rules below) |
| `PointRange` | Pure: candidate → `[low, high]` points (formula below) |
| `Ranker` | Pure: impact, effort, confidence, priority; sort and cut to `max-candidates` |
| `RecommendationWriter` | One `extractStructured` call (system prompt + JSON schema from `classpath:recommendations/`), strict parsing, verbatim-quote check (REQ-7) |
| `TemplateText` | Fallback title/why/start-here per type from message keys (REQ-8) |
| `Verifier` | Pure two-proportion comparison with pooling (REQ-14) |
| `RecommendationRepository` | Account-scoped reads/writes, key merge, status transitions |
| `RecommendationJob` | Called after `ScoreSnapshotJob` in the poller sweep; one transaction per scan under SKIP LOCKED (REQ-24) |
| `RecommendationsController` | List, get, patch status (REQ-20, REQ-21) |
| `TranslationService` | Lazy per-locale text translation with cache (REQ-9) |

### Candidate rules (REQ-1, REQ-2)

All over the latest window's answers with data, per language (a candidate targets one measurement language).

| Type | Rule (affected = …) | Target |
| --- | --- | --- |
| `enter_cited_sources` | third-party domain cited in ≥ 3 answers that name a competitor and not the own brand | domain |
| `close_competitor_gap` | competitor named first in ≥ 30 % of a prompt group's answers where the own brand is absent | competitor × topic |
| `create_faq` | topic `how_to` or `reviews` with own presence < 25 % | topic |
| `comparison_content` | topic `comparison` or `alternatives` with own presence < 25 % | topic |
| `amplify_positive` | own mentions with sentiment positive ≥ 60 % in a topic, presence < 60 % | topic |
| `increase_prominence` | own presence ≥ 30 % but mean own position > 2 | topic or engine |
| `increase_visibility` | one engine's own presence ≥ 20 points below the best engine's | engine |
| `quote_block` | own domain cited in < 10 % of answers that name the own brand | own domain |
| `track_emerging_competitor` | untracked brand named in ≥ 15 % of answers | brand name |
| `technical` | one per failed or partial check of the latest web audit (web-audit REQ-9) | check id |

Thresholds live in `RecommendationProperties` (calibrated in beta), not in plans.

### Point range (REQ-3)

For a candidate with `a` affected answers out of `N` window answers, of which `m` already name the
own brand, the presence term can rise by at most `(a − m) / N`. Low and high assume the action wins
25 % and 75 % of the reachable answers:

```
presence gain  = 100 × (a − m) / N × {0.25, 0.75}
points         = w_P × presence gain + w_axis × axis gain   (axis = R for prominence, V for gap, A for sources/quote)
```

`w` are the current `geo-score` weights; secondary axis gains use the same 25 %/75 % assumption on
their own denominators. Rounded to 0.5; a range whose high is below 0.5 drops the candidate.

### Impact, effort, confidence, priority (REQ-4)

- impact: high if range midpoint ≥ 3, medium ≥ 1, else low.
- effort: fixed per type (low: `quote_block`, `amplify_positive`, `track_emerging_competitor`; medium: `create_faq`, `increase_prominence`, `technical`; high: `enter_cited_sources`, `close_competitor_gap`, `comparison_content`, `increase_visibility`).
- confidence: high if `a ≥ 30` and the gap holds on ≥ 2 engines, medium if `a ≥ 10`, else low.
- priority = midpoint × {low 0.5, medium 0.75, high 1.0}; labels `p1` (top third), `p2`, `p3`.

### Recommendation agent call (REQ-6, REQ-7)

Input (JSON, ≤ ~12k tokens): brand, domain, interface locale, per candidate its id, type, target,
measurement language, numbers, affected prompts (text, engine, brand named first) and up to 3
answer excerpts of `excerpt-chars` around the relevant mention or absence. Output schema per
candidate: `{ id, title, whyItMatters, startHere, assumptions[], evidence: { unitId, quote } }`.
Quotes not found verbatim in that unit's answer are dropped (REQ-7). Candidates the model omits get
template text. Recorded in `recommendation_llm_call` like `onboarding_llm_call`.

### Verification (REQ-13..REQ-15)

Baseline at `done`: `(hits₀, n₀)` over affected answers in the window. After: `(hits₁, n₁)` from
scans analysed after `done_at` (pooled up to 3). Difference `p₁ − p₀` with a Newcombe (Wilson-based)
95 % interval; low > 0 → `verified`, else `no_impact`. Stored with both Wilson intervals for the UI.

### API

- `GET /v1/projects/{projectId}/recommendations?status=&type=&locale=&engine=` → `{ state, generatedForScanId, items: [RecommendationSummary], hiddenByPlan }` where `hiddenByPlan` counts open items beyond the plan cap (REQ-17).
- `GET /v1/projects/{projectId}/recommendations/{recId}` → `RecommendationDetail` (summary + whyItMatters, startHere, assumptions, evidence[], affectedPrompts[], citedDomains[], verification?).
- `PATCH /v1/projects/{projectId}/recommendations/{recId}` `{ "status": "in_progress" }` → detail; 409 `reason=invalid_transition`; 403 `limit=verification` when a Free account marks `done`.
- Text fields are returned in the requested `Accept-Language` interface locale (REQ-9), with `textLocale` saying which was served.
- Record names are prefixed (`RecommendationSummary`, `RecommendationEvidence`, …) so springdoc schema names never collide (dashboard T9/T10 lesson).

### Web

- Rail entry "Recommendations" → `/projects/[id]/recommendations`: filter by status/language/engine, cards with title, type, `RangeBar`, priority/impact/effort/confidence chips, status select (server action), "scans open" count.
- Detail page: why it matters, start here, evidence quotes (plain text, highlighted mention), affected prompts linking to `/answers?promptId=&engine=`, cited domains, assumptions, verification before/after as two `WhiskerRow`s.
- Overview: "Opportunities" card with the top 3 open (REQ-22); Free shows "3 of N" with the upgrade note when `hiddenByPlan > 0`.
- Outlook projection fan reads the history `projection` (REQ-19); no web change beyond what T2 renders.

## Data model

Flyway `V11__recommendations.sql`:

```sql
recommendation_run(id, account_id, project_id, scan_id UNIQUE, status ('running'|'done'|'failed'|'skipped'),
  reason, candidates int, written int, attempts smallint, created_at, finished_at)

recommendation(id, account_id, project_id, key text, type, target jsonb, measurement_locale,
  status ('open'|'in_progress'|'done'|'verified'|'no_impact'|'dismissed'),
  priority numeric, priority_label, impact, effort, confidence, points_low numeric(4,1), points_high numeric(4,1),
  affected jsonb,            -- prompts × engines × locales, answer counts
  evidence jsonb,            -- [{unitId, quote, source: model|excerpt}]
  text jsonb,                -- {locale: {title, whyItMatters, startHere, assumptions[]}, source: model|template}
  scans_open int, first_scan_id, last_scan_id,
  baseline jsonb, verification jsonb, status_changed_at, done_at, created_at, updated_at,
  UNIQUE (project_id, key))

recommendation_llm_call(id, account_id, project_id, run_id, purpose ('write'|'translate'), locale,
  requested_model, model, input_tokens, output_tokens, cost_chf numeric(12,6), price_version, latency_ms,
  outcome, created_at)
```

Every query filters by `account_id` (NFR-05). `UNIQUE (project_id, key)` makes the merge (REQ-12)
an upsert; `dismissed` rows keep their key so they are not recreated (REQ-16).

## Error handling and idempotency

- `recommendation_run.scan_id` is unique; the job takes `FOR UPDATE SKIP LOCKED` on pending runs, so concurrent pollers never double-generate. A failed run retries up to 3 times with backoff, then `failed`; the score and dashboard are unaffected (REQ-24).
- The agent call happens outside the row lock; results are written in one transaction with the merge.
- Window below 30 answers → run `skipped` with `reason=insufficient_data` (REQ-5).
- Budget guard paused or `enabled=false` → template text only (REQ-8, REQ-25).

## Cost and limits

- One Sonnet call per analysed scan, input bounded by `max-candidates` × 3 excerpts × `excerpt-chars`; translations with Haiku, cached per locale. Target ≤ CHF 0.25 per scan (PRD), measured in `recommendation_llm_call`.
- Plan caps (REQ-17) as new `plans.json` fields: `recommendationsVisible` (3, 10, 25, 25, null) and `recommendationVerification` (false, true, true, true, true). Core reads them through the existing plans loader.

## Testing strategy (tests, evals, Lighthouse where relevant)

- **Unit** (pure): each candidate rule with fixtures at and around its threshold; point range arithmetic; ranking; verifier decisions (clear gain, no change, pooling, insufficient).
- **Integration** (Testcontainers): job idempotency under two concurrent sweeps; key merge across scans; dismissed not recreated; template fallback when the scripted adapter refuses or returns invalid JSON; quote check drops non-verbatim quotes; account isolation and 409/403 on the API; plan cap and `hiddenByPlan`.
- **Contract**: regenerated `packages/api-contract` per endpoint PR; no schema name collisions (a test asserts unique schema names in the generated document).
- **Web unit**: mapping helpers (status options per plan, range props, verification rows).
- **E2E**: extend the seeded dashboard spec with a seeded recommendation: list, detail, status change, axe in both themes.
- **Eval (later)**: a small rubric set (specificity, grounded in evidence, actionable first step) scored on beta scans before changing the agent prompt or model.
