# geo-score — Design

Implements: REQ-1..REQ-19  ·  Constrained by: ADR-0003, ADR-0004, ADR-0005, ADR-0010, ADR-0012, ADR-0016, ADR-0019

## Overview

```
ScanAnalyser marks scan analysed ──► ScoreSnapshotJob (sweep on the extraction poller)
                                       │ WindowLoader: last 4 analysed scans ≤ this scan
                                       │ AnswerFacts: one row per answer with data
                                       ▼
                                  ScoreCalculator (pure Java)
                                       │ Wilson (P, V, A, per engine, per brand)
                                       │ cluster bootstrap (R, composite)
                                       ▼
                     score_snapshot + score_snapshot_engine + score_snapshot_brand
ReResolveJob re-resolves a scan ──► deletes snapshots whose window holds it ──► sweep recomputes

GET /v1/projects/{id}/score          on-read calculation over the latest window (same seed as the snapshot)
GET /v1/projects/{id}/score/history  stored snapshots → points + version markers (+ projection: null)
```

Stored snapshots back the history, so every trend point is reproducible. The summary (T4) is
computed on read from the same answer facts: unfiltered, it uses the snapshot's seed and inputs and so
returns the same numbers (a test pins this); filtered views (engine, language, topic) run the same
calculator on the matching answers. It is cheap (a few thousand rows), and one code path serves both.

## Components and interfaces

Package `com.geomaster.core.score`.

- **`AnswerFact`** (record): `unitId, scanId, promptId, locale, topic, engine, modelVersion,
  ownMentioned, ownPosition (nullable), brandMentions Map<UUID,Integer> (tracked brands, 0/1 per
  answer after the resolver's collapse), untrackedMentions, citations, ownCited`.
- **`AnswerFactRepository`**: one SQL over `scan_unit` (status `done`) ⋈ `answer_extraction`
  (status `done`, the scan's extractor version) ⋈ `prompt` (topic) left-joined to aggregated
  `scan_mention` and `scan_citation`, filtered by `account_id` and the window's scan ids. A second
  count query returns answers without data (extraction `failed`).
- **`WindowLoader`**: the window for a scan = the 4 latest scans of its project with
  `status IN ('completed','partial') AND analysed_at IS NOT NULL AND finished_at <= :end`, ordered
  by `finished_at`.
- **`ScoreCalculator`** (pure, no Spring): `ScoreResult calculate(List<AnswerFact>, Weights,
  TechnicalInput (nullable), long seed)`.
  - `Wilson.interval(successes, n)` with z = 1.96, returned in percent, clamped to 0–100.
  - P: successes = answers with `ownMentioned`; n = answers.
  - R: mean of `max(0, 1 − (pos − 1)/5)` over own mentions; n = own mentions.
  - V: own mentions ÷ (own + competitor mentions); n = own + competitor mentions.
  - A: answers with `ownCited` ÷ answers with citations; n = answers with citations.
  - Composite: weighted sum; axes with n = 0 contribute 0 (REQ-6); without T, weights are rescaled
    by 1/0.90 and the formula version is `geo-1-noT` (REQ-5). Sufficient when answers ≥ 30.
  - Bootstrap: clusters keyed by `(promptId, locale)`; B = 2,000 resamples of clusters with
    replacement; R and composite recomputed on each; 2.5th/97.5th percentiles. `SplittableRandom`
    seeded with the first 8 bytes of sha256(`projectId|windowEndScanId|formulaVersion|filters`)
    (REQ-3). R's interval comes from the same resamples.
  - Per engine: answers, own-mentioned answers, Wilson presence.
  - Per brand (own + every non-deleted competitor, plus competitors deleted but present in the
    window): mentions and share = brand mentions ÷ (own + competitor mentions), Wilson interval.
- **`Weights`**: from config `geomaster.score.weights.*` with `geomaster.score.formula-version`;
  a unit test pins weights → version, like the extractor fingerprint, so changing a weight without
  bumping the version fails the build.
- **`ScoreSnapshotJob`**: sweep after each extraction-poller drain, next to `ScanAnalyser` and
  `ReResolveJob`. Picks analysed scans with no snapshot for the current formula version, oldest
  first, `FOR UPDATE SKIP LOCKED` on the scan row, computes and writes in one transaction with
  `INSERT … ON CONFLICT (scan_id, formula_version) DO UPDATE` (REQ-10).
- **Invalidation**: `ReResolveJob` deletes, in its transaction, snapshots whose `window_scan_ids`
  contain the re-resolved scan (REQ-9). The sweep then recomputes them. The formula version is part
  of the key, so a formula bump recomputes every scan's snapshot lazily, oldest first.
- **`ScoreController`**:
  - `GET /v1/projects/{projectId}/score?engine=&locale=&topic=` → `ScoreSummaryView`.
  - `GET /v1/projects/{projectId}/score/history?from=` → `ScoreHistoryView`.
  - Unknown filter values → 422 with the field name (`InvalidInputException`, like every other core
    endpoint). Filters outside the project's engines or languages return insufficient figures with
    `n = 0`, not an error.
- **DTOs** (records, OpenAPI via springdoc, contract regenerated):

  ```text
  ScoreSummaryView {
    state: no_data | scanning | ready
    windowEndScanId, formulaVersion
    window: [{ scanId, finishedAt, status }]
    filters: { engine?, locale?, topic? }
    answers, answersWithoutData, minAnswers (30)
    score: Estimate
    axes: [{ axis: presence|prominence|share_of_voice|authority|technical,
             weight, status: ok|insufficient|pending, estimate: Estimate }]
    engines: [{ engine, model, answers, hits, presence: Estimate }]
    shareOfVoice: [{ brandId, name, kind: own|competitor, mentions, share: Estimate }]
    untrackedMentions
    versions: { formula, extractor, resolver, models: { openai?, gemini?, claude? } }
  }
  Estimate { value?, low?, high?, n, sufficient }   // value/low/high absent when !sufficient

  ScoreHistoryView {
    points:  [{ scanId, finishedAt, formulaVersion, value?, low?, high?, n, sufficient }]
    markers: [{ at (point index), changes: [{ kind: formula|extractor|resolver|model,
                engine?, from, to }] }]
    historyMonths        // the plan's limit: null = unlimited, 0 = latest point only
    limitedByPlan        // older snapshots exist that the limit hides (upgrade prompt, FR-DSH-06)
    projection: { steps, low, high } | null
  }
  ```

  Values are percentages rounded to one decimal; the web rounds for display.

## Mapping to web components (consumed by `dashboard`)

| Field | Component (`apps/web/src/components/ui/`) |
| --- | --- |
| `score` | `RangeStat` (value, low, high; `kind="score"`); `InsufficientData` when `!sufficient` |
| `axes[]` | `WhiskerRow` per axis (+ `WhiskerScale`); `pending` T shows a text note, no whisker |
| `engines[]` | `DotMatrix` (`total = answers`, `hits`) and a `WhiskerRow` for presence |
| `shareOfVoice[]` | `ShareBars` rows (`share`, `low`, `high`; series `you` for own, `rival-1..3` then `neutral`) |
| `history.points` / `markers` / `projection` | `Outlook` (`OutlookPoint`, `OutlookMarker`, `OutlookProjection` in `lib/outlook.ts`) |

`OutlookMarker` is `{ at, label }`; the web builds the localized label from `changes`.

## Data model

Flyway `V9__geo_score.sql`:

```sql
score_snapshot (
  id uuid PK, account_id → account, project_id, scan_id (window end),
  formula_version text, window_scan_ids uuid[] NOT NULL,
  answers int, answers_without_data int,
  score, score_low, score_high numeric(5,2) NULL, score_n int,
  p, p_low, p_high, p_n | r… | v… | a… | t… (t NULL while pending),
  untracked_mentions int, versions jsonb NOT NULL, seed bigint, computed_at timestamptz,
  UNIQUE (scan_id, formula_version),
  FK (scan_id, account_id) → scan, FK (project_id, account_id) → project)
CREATE INDEX ON score_snapshot (project_id, computed_at);
CREATE INDEX ON score_snapshot USING gin (window_scan_ids);

score_snapshot_engine (snapshot_id → score_snapshot ON DELETE CASCADE, account_id, engine,
  model text, answers int, hits int, presence, low, high numeric(5,2) NULL, PK (snapshot_id, engine))

score_snapshot_brand (snapshot_id → score_snapshot ON DELETE CASCADE, account_id, brand_id → brand,
  mentions int, share, low, high numeric(5,2) NULL, PK (snapshot_id, brand_id))
```

Index `scan_mention (scan_id, brand_id)` is added if `EXPLAIN` on the fact query needs it (T2).
History reads use the latest formula version per scan.

## Error handling and idempotency

- Snapshot writes are one transaction with upsert; a crash leaves the scan without a snapshot and
  the next sweep retries.
- A scan whose extractions all failed produces a snapshot with `answers = 0` and every figure
  insufficient, not an error.
- `partial` scans count in the window: their done answers are real samples; failed units are not
  answers. The window lists each scan's status so the UI can say so.
- Deleted competitors stay in the snapshot that saw them (soft delete), so history is stable.
- Read endpoints never compute snapshots; if the latest analysed scan has no snapshot yet (sweep
  pending), the summary serves the previous snapshot and `state = ready`.

## Cost and limits

- No model calls: computation is SQL plus in-memory math. Premium window ≈ 250 × 3 × 4 = 3,000
  answers; 2,000 bootstrap resamples over ≤ 1,000 clusters ≈ 6 M additions, well under 100 ms.
- History length comes from `plans.json` `historyMonths` (`null` = unlimited, `0` = latest point
  only) (ADR-0010), read from the account's plan in the database. The cut-off is `now − historyMonths`
  on the window end scan's `finished_at`; `from` (a UTC date) can only narrow it. Markers compare
  consecutive returned points.

## Testing strategy (tests, evals, Lighthouse where relevant)

- **Unit** (`ScoreCalculatorTest`, `WilsonTest`):
  - Wilson against published values (e.g. 0/10, 5/10, 10/10, 20/100).
  - Hand-computed P, R, V, A and composite on a small fixture; weights rescaling without T.
  - Zero-denominator axes → 0 in composite, insufficient on the axis.
  - Sufficiency boundary 29 vs 30 answers.
  - Bootstrap determinism (same seed → same interval) and coverage sanity (a simulated p = 0.2
    population: the 95 % interval contains 0.2 in ≥ 93 % of 500 runs).
  - Weights → formula version pin.
- **Integration** (Testcontainers):
  - Analysed scan → snapshot; second sweep is a no-op.
  - Window of 4 with a 5th scan; partial scan included; failed extractions counted apart.
  - Alias edit → re-resolution → snapshot recomputed with new V.
  - Summary filters; history with markers on a model-version change; `historyMonths` cut-off.
  - Account isolation (404) on both endpoints.
- **Contract**: `packages/api-contract` regenerated; CI contract-drift check passes.
