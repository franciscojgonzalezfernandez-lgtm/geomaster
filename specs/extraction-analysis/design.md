# extraction-analysis — Design

Implements: REQ-1..REQ-24  ·  Constrained by: ADR-0005, ADR-0007, ADR-0010, ADR-0012, ADR-0013, ADR-0019

## Overview

Two stages, split so the expensive one is shared and the cheap one is per tenant:

1. **Extraction (shared, LLM).** One extraction per `llm_call` × extractor version. Brand-agnostic:
   the model lists every brand the answer names, with sentiment, recommended flag and an evidence
   quote. Cache hits across accounts reuse it, exactly like the answers themselves (FR-SCN-04).
2. **Resolution (per project, deterministic).** Maps extracted names to the project's own brand,
   competitors or `untracked`, classifies cited domains, and writes `scan_mention` rows. No model
   call, so it is free to re-run when the user edits brands (REQ-15).

```
scan_unit done ──► ensure answer_extraction(llm_call, ext-vN) ──► ExtractionWorker
                                                                   │ ProviderAdapter.extractStructured
                                                                   │ (Claude Haiku 5.5, JSON schema)
                                                                   ▼
                     grounding check + positions (Java) ──► answer_brand rows
scan finalized + all extractions terminal ──► MentionResolver(project brands) ──► scan_mention, scan_citation_class
                                                                   └──► scan.analysed_at, versions.extractor/resolver
```

## Components and interfaces

- **`ProviderAdapter.extractStructured(StructuredRequest) → StructuredResult`** (ADR-0007). Default
  method throws `UnsupportedOperationException`; implemented by the Claude adapter. `StructuredRequest`
  holds system prompt, user content blocks, JSON schema, `maxTokens`, effort. `StructuredResult` holds
  the raw JSON string, stop reason, model, model version, tokens, latency. Cost is computed by the
  existing `CostCalculator` from `geomaster.extractor.prices.*`.
- **`AnthropicClients`** (new, `providers.claude`): builds one thread-safe `AnthropicClient` from
  `ANTHROPIC_API_KEY` with the official Java SDK (`com.anthropic:anthropic-java`, pinned). Shared by the
  extractor and the later `ClaudeAdapter` (scan-engine T9), so T9 only adds `answerWithSearch`. Until
  T9 the `ClaudeAdapter` is built inside the extractor bean only (not registered as an engine
  adapter), and the extractor is off unless `EXTRACTOR_ENABLED=true`.
- **Length limits:** structured outputs reject `minLength`/`maxLength`, so the 200-char name and
  evidence limits are enforced in code: an empty or over-long name drops the brand, an over-long
  quote is cut to its first 200 characters (still verbatim).
- **Extractor request** (Messages API):
  - model `claude-haiku-5-5` (config `geomaster.extractor.model`; NFR-12).
  - Structured outputs: `output_config.format` with type `json_schema` and the schema below.
  - Effort `low` (`output_config.effort`). Haiku 5.5 runs adaptive thinking by default; thinking
    `disabled` is accepted at effort `high` or below and was tried first, with the eval deciding (T4).
    The eval chose `adaptive` (ext-2): with thinking off, whole lists of resorts flipped between
    runs and precision stayed at 0.94–0.945.
  - `max_tokens` 8,000 (ext-2; 2,000 cut off 12 of 131 answers once thinking was on).
  - No `temperature` (rejected on current API versions).
  - System prompt (fixed, cacheable): the extraction rules, with the answer passed in the user turn
    inside a delimited document block, labelled as data (REQ-11).
- **Output schema** (`extractor-v1.schema.json`, `additionalProperties: false` everywhere):

  ```json
  { "brands": [ { "name": "string", "domain": "string|null",
                  "sentiment": "positive|neutral|negative",
                  "recommended": "boolean", "evidence": "string ≤ 200 chars" } ] }
  ```

  "Brand" means a named company, product, venue, school or service that a customer could choose.
  Places, generic categories and the AI engines themselves do not count. Few-shot examples in all
  four languages live in the prompt.
- **Prompt v2** (`extractor/prompt-v2.txt`, ext-2; schema unchanged), from the T9 baseline errors:
  - Software, apps, platforms, marketplaces, booking and comparison sites, banks, insurers and
    publications count, also when only mentioned in passing or in a long list or a table.
  - Ski resorts, ski areas and destinations are places, even in "alternatives to" lists or tables
    of resorts. A resort's operating company, school or pass counts.
  - Sources that appear only as citation links or bare URLs are citations, not mentions.
  - A bracketed abbreviation after a name is not part of the name.
- **`ExtractorVersion`**: `ext-<n>` from config, plus a fingerprint (sha256 of prompt template,
  schema, model, effort, thinking, max tokens). A unit test pins fingerprint → version, so changing
  any input without bumping the version fails the build (REQ-17).
- **`GroundingCheck` + `PositionLocator`** (pure Java): fold both sides (NFC, lower case,
  typographic quotes and dashes as ASCII, hyphens as spaces, Markdown `*_\`` marks removed, whitespace
  collapsed). A brand is kept only when its name or domain host appears as a whole word **and** its
  evidence quote (outer quotes and ellipses dropped) appears verbatim; otherwise it is dropped and
  counted (REQ-7). Positions are 1..n by the earliest index of name, domain or quote; ties keep the
  model order (REQ-8). Aliases are tenant data and are not used here; the resolver applies them.
- **`UrlScanner`** (pure Java): `llm_call_citation` URLs first, then literal `http(s)://` and `www.`
  URLs in the text; the same page counts once (no fragment, `utm_*`, trailing slash or `www.`;
  http as https), keeping the provider copy. Hostless or > 2048-char URLs are skipped (REQ-9).
- **`ExtractionWorker`**: the same SKIP LOCKED claim, lease, backoff and circuit-breaker helpers as
  `ScanWorker`, on table `answer_extraction`. It has its own concurrency setting
  `geomaster.extractor.concurrency` (REQ-10).
- **`ExtractionEnqueuer`**: called from `ScanQueueRepository.markDone`, the transaction that marks a
  unit `done` (fresh answer or cache hit), via `INSERT … ON CONFLICT (llm_call_id, extractor_version)
  DO NOTHING` (REQ-4). It queues nothing while no extractor is configured, so answers produced with
  the extractor off are not extracted later.
- **Billing on failure:** a refused, cut-off or invalid reply was still billed, so its tokens and
  cost are added to the extraction row on every attempt; only provider errors before a reply add
  nothing (REQ-16). Exhausted retries end as `failed` / `max_attempts`.
- **`BrandNormalizer` + `MentionResolver`**:
  - Normalisation: strip accents; lower-case; drop punctuation; drop legal suffixes; for domains,
    drop the scheme, `www.` and the TLD so the stem remains.
  - Matching is exact on normalised alias sets. Same-brand duplicates collapse to the earliest
    position (REQ-12..REQ-14).
  - The resolver version is `res-<n>`.
- **`MentionResolver`** details (T6):
  - A mention matches on its name key or the stem of the domain the answer gave. Untracked names
    collapse by key like tracked ones, and positions are renumbered 1..n after collapsing.
  - res-2: a name with a trailing bracket ("Zurich International School (ZIS)") that does not match
    also tries the key of the part before the bracket, then the key of the bracket content.
  - A cited domain belongs to a brand when it equals one of the brand's domain aliases, is a
    subdomain of one, or has the same stem (another TLD). The own brand wins a tie.
  - Citations are classified for every done unit, even when its extraction failed: they need no
    model call.
- **`ScanAnalyser`**:
  - Runs as a sweep on the extraction worker's poller after each drain, instead of being called
    from `ScanFinalizer`. A sweep needs no changes to the scan worker, and it also picks up scans
    whose extractions all finished before the scan did.
  - A scan is ready when it is finished, not yet analysed, and none of its `done` units has an
    extraction for the current version that is still queued or running.
  - Each scan is handled in one transaction under `FOR UPDATE SKIP LOCKED`. In that transaction it
    rewrites the scan's mentions and citations, sets the totals and `analysed_at`, and merges
    `versions.extractor` (version and fingerprint) and `versions.resolver` (REQ-16, REQ-18).
  - Extraction cost is added once to `scan.cost_chf` and stored in `extraction_cost_chf`. Like the
    answer itself, a shared extraction is paid only by the unit that made the fresh call, never by
    cache hits.
  - **ReResolveJob** (REQ-15) is the second sweep:
    - Every brand or alias edit bumps `project.brands_version` (V8).
    - Analysed scans whose `scan.brands_version` is behind their project's are re-resolved with the
      extractor version stored in their `versions`, without any model call.
    - The edit and the sweep never block each other. An edit that commits during a re-resolution
      leaves the scan behind again, so the next sweep picks it up.
  - With the extractor off, nothing is analysed.
- **`BrandsController`** `/v1/projects/{id}/brands` (GET, POST competitor, PATCH brand, DELETE
  brand / alias) and **`MentionsController`** `GET /v1/scans/{id}/mentions` (REQ-23, REQ-24). The
  OpenAPI contract is regenerated in the same PR.
- **Telemetry**: `ScanTelemetry.extraction(...)` emits the span `chat claude-haiku-5-5` with
  `gen_ai.operation.name=chat`, usage, `geomaster.cost_chf`, `geomaster.extractor.version` and
  `geomaster.extraction.grounding_rejections`. Its session id is the scan that enqueued it (REQ-19).

## Data model

Flyway `V6__extraction_analysis.sql`:

```sql
brand            (id, account_id, project_id, kind own|competitor, name, created_at, deleted_at)
                 UNIQUE (project_id) WHERE kind='own' AND deleted_at IS NULL
brand_alias      (id, account_id, project_id, brand_id, kind name|domain, value, normalized, created_at, deleted_at)
                 UNIQUE (project_id, normalized) WHERE deleted_at IS NULL
answer_extraction(id, llm_call_id → llm_call, extractor_version, status queued|running|done|failed,
                  status_reason, attempts, next_attempt_at, locked_until, model, model_version,
                  input_tokens, output_tokens, cost_chf numeric(12,6), price_version, latency_ms,
                  grounding_rejections, created_at, finished_at,
                  UNIQUE (llm_call_id, extractor_version))
answer_brand     (extraction_id, ordinal, name, normalized, domain, sentiment, recommended,
                  evidence, position, PRIMARY KEY (extraction_id, ordinal))
scan_mention     (account_id, scan_id, scan_unit_id, extraction_id, ordinal → answer_brand,
                  brand_id NULL = untracked, extracted_name, position, sentiment, recommended,
                  resolver_version, PRIMARY KEY (scan_unit_id, ordinal),
                  UNIQUE (scan_unit_id, brand_id) WHERE brand_id IS NOT NULL)
scan_citation    (account_id, scan_id, scan_unit_id, url, domain, source provider|text,
                  class own|competitor|third_party, brand_id NULL, resolver_version,
                  PRIMARY KEY (scan_unit_id, url))
scan             + analysed_at, extraction_cost_chf, answers_extracted, extractions_failed,
                   grounding_rejections
```

Flyway `V8__scan_analysis_brands_version.sql` (T6): `project.brands_version`, `scan.brands_version`,
and partial indexes for the two sweeps.

- **Shared rows.** `answer_extraction` and `answer_brand` hang off the shared `llm_call`, like
  `llm_call_citation`, and carry no tenant data. Every tenant-owned table (`brand`, `brand_alias`,
  `scan_mention`, `scan_citation`) has `account_id`, and every query filters by it.
- **Deletes.** Brand and alias deletes are soft, so past `scan_mention` rows keep their `brand_id`
  (REQ-3).

## Error handling and idempotency

- **Idempotent enqueue.** The unique constraint makes enqueueing safe to repeat.
- **Safe worker crashes.** A crashed worker's lease expires and the row is claimed again. Results
  are written in one transaction (extraction row and `answer_brand` rows), so a retry never
  duplicates them.
- **Retryable failures:** timeouts, 429, 5xx, `stop_reason = max_tokens`. These retry with backoff
  up to `geomaster.extractor.max-attempts`.
- **Terminal failures:**
  - `stop_reason = refusal`: Haiku 5.5 has no server-side fallback, so it is terminal with reason
    `refused`.
  - Schema-invalid JSON: terminal with reason `invalid_output`.
- **Effect of failures.** Failed extractions count as "answer without data": the scan is still
  analysed, and `geo-score` excludes them from denominators and shows the count.
- **Resolution** is a pure function of (extractions, brand set, resolver version). For each scan it
  deletes and re-inserts that scan's `scan_mention` / `scan_citation` rows in one transaction.

## Cost and limits

| Item | Value |
| --- | --- |
| Model | Claude Haiku 5.5: USD 0.10 / 1M input, 0.50 / 1M output (prompts ≤ 100K tokens) |
| Typical extraction | ~1.2K system (cached prefix) + ~1.5K answer in, ~400 out ≈ USD 0.0005 |
| Share of the per-answer budget | ≈ 1 % of the CHF 0.05 budget. Cross-account reuse divides it further |
| Prompt caching | The system prompt is a stable prefix with `cache_control`. If it stays under the model's minimum cacheable length, it simply isn't cached (no error) |
| Batch API | −50 %. Deferred: it adds latency that manual scans would feel, for cents a month |
| Limits | `geomaster.extractor.max-tokens`, `.concurrency` and `.max-attempts`. The budget guard counts extraction cost in the monthly forecast |

Competitor limits are read from `plans.json` `competitorsPerDomain` (ADR-0010). `null` means no
limit.

## Testing strategy (tests, evals, Lighthouse where relevant)

- **Unit:**
  - `BrandNormalizer` with a table of variants, e.g. "Ride Flumserberg", "rideflumserberg.ch",
    "RIDE-Flumserberg AG", "Skischule Flumserberg GmbH" ≠ "Ride Flumserberg".
  - `GroundingCheck`, `PositionLocator` and `UrlScanner`.
  - The `ExtractorVersion` fingerprint pin.
- **Integration** (Testcontainers, `FakeAdapter.extractStructured`):
  - Enqueue on unit done, plus reuse on a cache hit.
  - Retry, refusal and invalid-output paths.
  - Analysis ends with the scan analysed and cost added.
  - Re-resolution after an alias edit.
  - Account isolation on the brands and mentions APIs.
  - Competitor limit per plan.
- **Eval suite** (`apps/core/src/eval/`, Gradle task `:core:extractorEval`):
  - Dataset `extractor/dataset-v1.jsonl`, at least 30 answers per language (v1: 131 answers, 952
    labels). Prompts live in `extractor/prompts-v1.jsonl` (CH, DACH, FR and ES markets, the six
    topics, dogfooding rideflumserberg.ch). Answers are real OpenAI answers with web search,
    collected through the production `OpenAiAdapter` by `EvalDatasetBuilder` (billed, flag-gated,
    resumable). Labels are drafted by Claude Opus 5.5 and reviewed by the owner on the page built by
    `src/eval/review/review_page.py`.
  - `EvalDatasetTest` (free, always on) checks shape and consistency: ids, ≥ 30 answers per locale,
    names and variants present in the answer as whole words, positions 1..n by first appearance,
    valid sentiments, and `reviewed: true` on every line.
  - Each label lists the brands (canonical name plus accepted variants), their sentiment and their
    order.
  - Scoring (`EvalScorer`, pure, unit-tested in `EvalScorerTest`):
    - Micro precision and recall on (answer, brand) after resolution, overall and per language. Each
      gold brand becomes a tracked brand whose name and variants are its aliases (domain-like variants
      are domain aliases); the production `GroundingCheck` and `MentionResolver` then run on the model
      output. A mention resolved to a gold brand is a true positive; an untracked one is a false
      positive; a gold brand nothing resolves to is a false negative. A failed extraction makes all its
      gold brands false negatives.
    - Citation-only brands (owner decision, 2026-11-29): a gold or predicted brand whose forms appear
      only inside markdown citation links or bare URLs is a cited source. Citation classes and the
      Authority axis already cover it, so it counts neither as a hit, nor as a miss, nor as an
      extra. The report counts these brands as `citationOnlyExcluded`.
    - Position exact-match, as rank among the true positives (gold order vs predicted order), so one
      extra or missing brand does not shift every later position.
    - Sentiment and recommended accuracy over true positives.
  - Runner `ExtractorEval`, run only by `./gradlew :core:extractorEval` (it sets
    `-DextractorEval=true`). It binds the production `geomaster.extractor.*` config from
    `application.properties`, so env overrides such as `EXTRACTOR_MODEL` are evaluated exactly as
    they would run.
  - Gate: precision ≥ 0.95 and recall ≥ 0.90 overall. Per-language figures and position and
    sentiment accuracy are reported and tracked, not gating, until a beta baseline exists.
  - The report (`build/eval/extractor-report.json` and `.md`, also the job summary) is uploaded as
    a CI artifact. It lists the worst answers with missed and extra brands. It records the dataset hash,
    extractor version, cost and duration.
  - Cost per run ≈ 120 × USD 0.0005 ≈ USD 0.06.
- **CI:**
  - The `extractor-eval` job in `ci-core.yml` runs the paid eval when a pull request touches the
    `extraction` package (extractor, prompt, grounding, resolver), `resources/extractor/`, the Claude
    adapter, `BrandNormalizer`, `src/eval/`, the eval runner or scorer, the workflow itself,
    `geomaster.extractor.*` or `usd-to-chf` in `application.properties`, or the `anthropic-java`
    version. It also runs monthly (1st, 05:00 UTC, catches provider drift) and by hand. Pushes to
    `main` skip it.
  - Output cache (2026-11-29, to stop paying for unchanged extractors): every extraction is stored
    under `build/eval/cache/<extractor fingerprint>.jsonl` by answer id and answer hash, kept in the
    Actions cache. A run reuses an output only when the fingerprint (prompt, schema, model, effort,
    thinking, max tokens) and the answer text are unchanged, so a resolver, scorer or label change is
    scored for free on the same model outputs, and any extractor change calls the model again. The
    monthly run and a dispatch with `fresh=true` ignore the cache (provider drift, run-to-run noise).
    The report states how many extractions came from the cache.
  - It needs the `ANTHROPIC_API_KEY` repo secret.
  - It is a required check (REQ-22). The job always starts so the check never hangs as "expected";
    a `git diff` step against the base decides whether the paid eval runs or the job passes as
    skipped.
