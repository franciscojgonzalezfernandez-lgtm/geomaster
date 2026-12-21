# geo-score — Requirements

Traces to: PRD "Metodología de medición", FR-DSH-01 (score, axes, per-engine positioning, share of voice, trend), FR-DSH-05 (filters), NFR-01, NFR-04, NFR-13
Constrained by: ADR-0003 (core in Java), ADR-0004 (Postgres job queue), ADR-0005 (Flyway), ADR-0010 (plan limits), ADR-0016 (OpenAPI contract), ADR-0019 (merge on green CI)
Phase: B

`extraction-analysis` turns every answer into resolved mentions (`scan_mention`) and classified
citations (`scan_citation`). This spec turns those rows into the numbers the Overview shows: the GEO
Score with its 95 % interval, its five axes with intervals, per-engine answer counts, share of voice
per brand, and the score history with version markers. It computes them once per analysed scan over a
rolling window, stores them so they are reproducible (NFR-13), and serves them through two read
endpoints. Web wiring lives in `specs/dashboard`.

## Definitions

- **Answer**: a `scan_unit` with status `done` whose extraction for the scan's extractor version is
  `done` (an "answer with data"). Done units whose extraction `failed` are "answers without data":
  excluded from every denominator and reported as a count.
- **Window**: the latest 4 analysed scans of the project (`status` `completed` or `partial`,
  `analysed_at` set) up to and including a given scan. Fewer than 4 when the project has fewer.
- **Snapshot**: the stored result of the score computation for one window, keyed by the window's
  last scan and the formula version.
- **Axes** (PRD), each 0–100:
  - P Presence = answers naming the own brand ÷ answers.
  - R Prominence = mean over own-brand mentions of max(0, 1 − (position − 1) ÷ 5).
  - V Share of voice = own-brand mentions ÷ (own + competitor mentions). Untracked brands do not count.
  - A Authority = answers citing an own-class domain ÷ answers with at least one citation.
  - T Technical diagnosis = weighted audit checks passed (`web-audit`).
- **GEO Score** = 0.35 P + 0.20 R + 0.20 V + 0.15 A + 0.10 T, formula version `geo-1`.

## Decisions (confirmed by the owner, 2026-12-02)

1. Before `web-audit`, the composite uses P, R, V and A with weights rescaled to sum to 1; T shows `pending`; formula version `geo-1-noT`, so the trend marks the switch to `geo-1` (REQ-5).
2. An axis with a zero denominator counts as 0 in the composite and is insufficient on its own (REQ-6).
3. Filtered views are computed on read; only the unfiltered snapshot is stored (REQ-11).
4. `projection` is defined now and stays null until `recommendations` (REQ-15).

## User stories

- As an SME owner, I want one GEO Score with its range so that I know in seconds whether AIs name my brand and how sure the number is.
- As a marketing lead, I want each of the five axes with its own range, per engine and per language, so that I know where to act.
- As a marketing lead, I want my share of voice next to each competitor's so that I see who wins the answers.
- As a user, I want the score history with marks where the formula, extractor or models changed so that I do not misread a method change as progress.
- As the owner, I want every number stored with the versions and window that produced it so that any metric is reproducible from literal answers.

## Acceptance criteria (EARS)

### Computation
- REQ-1: WHEN a scan of a project becomes analysed, THE SYSTEM SHALL compute and store one snapshot for the window ending at that scan with the current formula version.
- REQ-2: THE SYSTEM SHALL compute P, V and A as proportions with Wilson 95 % score intervals (z = 1.96), and R and the composite GEO Score with percentile bootstrap 95 % intervals.
- REQ-3: THE SYSTEM SHALL resample whole clusters of answers to the same prompt and language (all engines, samples and scans in the window) in every bootstrap, and SHALL seed the bootstrap from the snapshot key so that recomputing the same inputs returns the same interval.
- REQ-4: THE SYSTEM SHALL store, for every axis and for the composite, the estimate, the interval, the denominator (`n`) and whether it is sufficient; IF a denominator is below 30, THEN THE SYSTEM SHALL mark that figure insufficient, and the API SHALL return no estimate for it, only `n` and the threshold.
- REQ-5: WHILE the project has no technical diagnosis result (no `web-audit` yet), THE SYSTEM SHALL compute the composite over P, R, V and A with their weights rescaled to sum to 1, SHALL return T as `pending`, and SHALL record the formula version as `geo-1-noT`.
- REQ-6: IF an axis has a zero denominator inside a sufficient window (for example no own-brand mention, so R is undefined), THEN THE SYSTEM SHALL use 0 for that axis in the composite and report the axis itself as insufficient.
- REQ-7: THE SYSTEM SHALL store, per snapshot, per-engine counts (answers, answers naming the own brand, presence with Wilson interval) and per-brand share of voice (own brand and each competitor: mentions, share, Wilson interval), plus the count of untracked-brand mentions.
- REQ-8: THE SYSTEM SHALL store with each snapshot the window's scan ids, answer counts (with and without data), and the versions it depends on: formula, extractor, resolver and the engine models seen in the window (NFR-13).
- REQ-9: WHEN a scan in a snapshot's window is re-resolved after a brand edit (`extraction-analysis` REQ-15), THE SYSTEM SHALL recompute that snapshot without calling any model.
- REQ-10: THE SYSTEM SHALL compute snapshots idempotently: running the computation twice for the same window and formula version leaves exactly one snapshot with the same values.
- REQ-11: THE SYSTEM SHALL compute filtered figures (engine, language, topic) on read from the same window with the same calculator and the same sufficiency rule, without storing them.

### Read API
- REQ-12: WHEN a user reads a project's score summary, THE SYSTEM SHALL return, for the latest snapshot and the optional engine, language and topic filters: the GEO Score with interval and `n`; the five axes with weight, interval, `n` and status (`ok`, `insufficient`, `pending`); per-engine answer counts and presence; share of voice per tracked brand with interval; untracked mention count; answers without data; window scans with dates; and the versions.
- REQ-13: WHEN a project has no analysed scan, THE SYSTEM SHALL return the summary with state `no_data` (and `scanning` when a scan is queued or running) instead of 404.
- REQ-14: WHEN a user reads a project's score history, THE SYSTEM SHALL return one point per stored snapshot in time order (window end scan, its finish time, score, interval, sufficiency) limited by the plan's `historyMonths` from `plans.json` and an optional `from` date, plus a marker at every point whose formula, extractor, resolver or engine model version differs from the previous point, naming what changed.
- REQ-15: THE SYSTEM SHALL return a `projection` field on the history (steps ahead, low, high) that is null until `recommendations` supplies point ranges for open actions.
- REQ-16: THE SYSTEM SHALL scope every read and write by `account_id` and answer 404 for another account's project.
- REQ-17: WHEN these endpoints change, THE SYSTEM SHALL regenerate `packages/api-contract` in the same PR (ADR-0016).

### Performance and observability
- REQ-18: THE SYSTEM SHALL serve the summary and history in under 300 ms p95 for a Premium-sized window (250 prompts × 3 engines × 4 scans), so the dashboard stays under 2 s p95 (NFR-01).
- REQ-19: THE SYSTEM SHALL emit a `score.snapshot` span with project, window size, answers, formula version and duration.

## Out of scope
- Technical diagnosis checks themselves (`web-audit`); T is `pending` until that spec stores a result (web-audit REQ-8 then supplies T).
- Projection values (`recommendations`); the field is defined here and stays null.
- Weight calibration with beta data (an open PRD question); weights change only with a new formula version.
- Free-plan hiding of the trend (FR-DSH-06, launch phase); the history already honours `historyMonths` = 0 by returning only the latest point.
- Recommendations' "+X pt" ranges and impact verification (FR-REC-04).
- Web pages and component wiring (`dashboard`).
