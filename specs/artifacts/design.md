# artifacts — Design

Implements: REQ-1..REQ-22  ·  Constrained by: ADR-0004 (job queue), ADR-0005 (Flyway, pgvector), ADR-0007 (ProviderAdapter), ADR-0008 (RAG, hybrid retrieval), ADR-0010 (plan limits), ADR-0012 (observability), ADR-0016 (API contract)

## Overview

```
cited sweep ─▶ IndexJob.enqueueCited()                own-site sweep ─▶ IndexJob.enqueueOwn(limit)
                         │                                                 │
                         ▼                                                 ▼
                 index_page rows (pending) ── IndexWorker (SKIP LOCKED) ─────────────────────────
                     SiteCrawler.fetch (SiteReader guards + robots.txt) → Chunker → hash check
                     → EmbeddingProvider.embed (new chunks only) → rag_chunk (vector + tsvector)

web ─ POST …/recommendations/{recId}/artifacts {type} ─▶ ArtifactService (limit, budget, 409)
                         │  202 {artifactId, status: generating}
                         ▼
                 ArtifactWorker (SKIP LOCKED)
                     HybridRetriever (vector + FTS, RRF, project + locale) → ≤ 8 chunks
                     ArtifactGenerator: 1 extractStructured call (Sonnet) with type schema
                     GroundingCheck: source ids, JSON-LD facts in own chunks, 12-word copy check
                     → artifact_version (content, sources, cost) · status ready | failed
web ─ GET …/artifacts/{id} (poll while generating) · PATCH content · POST …/regenerate
```

Why indexing on scan and weekly, not at request time: generation must stay under ~30 s and the
cited pages are already known when a scan is analysed (ADR-0008 consequence). Indexing only runs for
plans that allow artifacts, so Free and Starter cost nothing.

## Components and interfaces

### Core (`com.geomaster.core.rag`)

| Component | Role |
| --- | --- |
| `RagProperties` | `geomaster.rag.*`: enabled, embedding provider/model/dimensions/price, maxOwnPages (40), maxCitedPages (25), refreshDays (7), maxChunks (8), chunkTokens (300–600) |
| `SiteCrawler` | Sitemap (`/sitemap.xml`, sitemap index) then home-page links, same domain + subdomains; `robots.txt` parsed for `GEOMASTER-rag`; delegates fetch to `SiteReader` guards (SSRF, redirects, size, timeout) |
| `Chunker` | Pure: HTML → sections by `h1`–`h3`; merges short sections, splits long ones on paragraphs; page language from `<html lang>` then a stop-word detector over EN/DE/FR/ES |
| `EmbeddingProvider` | New interface in `providers`: `embed(List<String>, purpose) → EmbeddingResult(vectors, model, tokens)`. First implementation `OpenAiEmbeddingProvider` (reuses `OPENAI_API_KEY`); model chosen by the T2 eval |
| `IndexJob` / `IndexWorker` | Sweeps every 10 min enqueue due sites and the newest analysed scan's most-cited URLs outside the client's site, competitors included since gap briefs need them (polled, not called by the analysis, so a failure never reaches a scan or score); claim with SKIP LOCKED and lease, one page at a time per project; hash-skip unchanged pages unless the embedding model changed (REQ-5); duplicate content or redirect target → `skipped`; outages are retried and keep the old chunks, 4xx and robots refusals drop them; record `rag_embedding_call` (REQ-6) |
| `HybridRetriever` | Two queries (cosine top 30 over chunks of the current embedding model, exact scan inside the project because the shared HNSW index filters after the scan; `ts_rank_cd` top 30 on any stemmed query word) filtered by account, project, locale; RRF with k = 60; ensures ≥ 2 own chunks when present, fetching them by vector if neither list holds them (REQ-7). No own chunks in the locale and `geomaster.rag.cross-language-fallback` on (default): vector-only across all locales (eval below) |

### Core (`com.geomaster.core.artifacts`)

| Component | Role |
| --- | --- |
| `ArtifactProperties` | `geomaster.artifacts.*`: enabled, model (`claude-sonnet-5-5`), maxOutputTokens, prices, allowed JSON-LD types |
| `ArtifactTypes` | Recommendation type → allowed artifact types (table below); output JSON schema per type from `classpath:artifacts/` |
| `ArtifactGenerator` | Builds the bounded input (≤ 6 answer quotes `e1…` × 600 chars, chunks `c1…` × 3,000 chars, as an untrusted document block), one `extractStructured` call per attempt with the type's schema (`classpath:artifacts/<type>-v1.json`, prompt `prompt-v1.txt`), strict parsing; a wrong shape or a grounding problem is retried with the problems listed, up to `maxAttempts` (2) calls, then `failed` (`invalid_output`, `ungrounded`, `refusal`); a provider exception returns `error` for the queue to retry; tokens and cost summed over attempts |
| `GroundingCheck` | Pure: shape per type (FAQ 5–10 items, answers ≤ 80 words), every claim-bearing item names ≥ 1 given source id, brief `sourcesToEarn` only cited URLs; JSON-LD parses, `@type` in the allow list (plus `Question`/`Answer` inside `FAQPage`), exact facts (name, address parts, email, currency) found in own chunks or equal to the brand, URLs on the client's domain or own pages, telephone by its last 9 digits, every number in any other value present in own chunks; 12-consecutive-word overlap with cited chunks (REQ-11..REQ-13) |
| `ArtifactService` | Plan limit per calendar month (ready and counted plus still generating, checked and inserted under a per-account advisory lock), budget guard, one-generating rule, versioning; while `geomaster.artifacts.enabled` is off the API answers 503 `artifacts_disabled` |
| `ArtifactWorker` | Polls every 5 s, claims up to 4 `generating` artifacts (SKIP LOCKED, 5-min lease, `attempts` as claim token), loads the recommendation's text in the artifact's language, prompts, quotes and cited domains, retrieves passages (none while RAG is off), runs the generator (which owns the grounding retry); provider or retrieval errors retry after 1 and 5 min, the third fails with `provider_error`; tokens and cost add up across attempts. Off with `geomaster.artifacts.worker-enabled=false` (tests) |
| `ArtifactsController` | Endpoints below |

### Recommendation type → artifact types (beta)

| Recommendation type | Brief | FAQ | Schema |
| --- | :-: | :-: | :-: |
| `create_faq` |  | ✓ | ✓ (FAQPage) |
| `comparison_content`, `close_competitor_gap` | ✓ |  |  |
| `enter_cited_sources`, `increase_visibility`, `increase_prominence` | ✓ |  |  |
| `quote_block`, `amplify_positive` | ✓ | ✓ |  |
| `technical` |  |  | ✓ (Organization, LocalBusiness) |
| `track_emerging_competitor` | — | — | — |

### Output schemas

- **brief**: `{ title, audience, searchIntent, keyMessages[{text, sources[]}], outline[{heading, points[{text, sources[]}]}], facts[{text, sources[]}], sourcesToEarn[{url, why}] }`
- **faq**: `{ items[{question, answer, sources[]}] }` (5–10 items, answers ≤ 80 words)
- **schema**: `{ jsonld: string, sources[] }`; allowed `@type`: FAQPage, Organization, LocalBusiness, SportsActivityLocation, Product, Service, Offer, Place, PostalAddress

`sources` are chunk ids (`c12`) or evidence ids (`e3`) from the input.

### Embedding model (REQ-8)

Candidates: OpenAI `text-embedding-3-small` (1536 dims, cheapest) and `text-embedding-3-large`
reduced to 1536 dims. Eval: 40 queries (10 per language) written from real recommendations of
rideflumserberg.ch, labelled relevant chunks from its site and cited pages; metric recall@8 of the
hybrid retriever. Pick the cheapest model within 3 points of the best. Result recorded here in T2.
The column is `vector(1536)`; a model with other dimensions needs a migration and a re-embed.

**Result (2026-12-05, provisional until the owner reviews the labels).** `./gradlew :core:retrievalEval`
over `src/eval/resources/rag/`: 96 chunks (rideflumserberg.ch in EN/DE/ES, 40 pages; 12 cited
third-party pages in EN/DE/FR as distractors) and 40 queries. The site has no French pages, so the
10 FR queries run across languages (no locale filter) and their relevant chunks are the EN/DE/ES
equivalents. Hybrid = vector + BM25 stand-in for Postgres full text, fused with RRF (k = 60).

| Model (1536 dims) | USD/M | Ranking | R@8 | R@3 | MRR | EN | DE | ES | FR (cross-language) |
|---|---|---|---|---|---|---|---|---|---|
| text-embedding-3-small | 0.02 | vector | 82.1 % | 64.0 % | 0.70 | 88.3 % | 90.0 % | 100 % | 50.0 % |
| text-embedding-3-small | 0.02 | hybrid | 76.3 % | 59.6 % | 0.60 | 96.7 % | 90.0 % | 95.0 % | 23.3 % |
| text-embedding-3-large | 0.13 | vector | 92.3 % | 77.5 % | 0.79 | 100 % | 93.3 % | 97.5 % | 78.3 % |
| text-embedding-3-large | 0.13 | hybrid | 76.9 % | 60.6 % | 0.65 | 96.7 % | 90.0 % | 97.5 % | 23.3 % |

Findings: in the page's own language both models are good enough with hybrid ranking. Across
languages the full-text side only matches third-party pages in the query language and drags recall
down, and the large model is clearly better on vectors (78 % vs 50 %). The cost gap is small in
absolute terms: re-embedding a 40-page site is about USD 0.007 with the large model against 0.001.
The literal rule above picks the small model; the decision (model, and whether T5 falls back to
vector-only cross-language retrieval when the artifact's language has no own chunks) is open with
the owner. Until then the default stays `text-embedding-3-small`.
T5 ships the cross-language fallback switched on (`RAG_CROSS_LANGUAGE_FALLBACK=false` restores the
literal REQ-7 behaviour); the owner can still decide otherwise.

## API

- `POST /v1/projects/{projectId}/recommendations/{recId}/artifacts` `{ "type": "faq" }` → 202 `ArtifactSummary`; 403 `limit=artifacts`; 409 `reason=already_generating`; 422 `reason=type_not_allowed`; 503 `reason=budget_paused` or `artifacts_disabled`.
- `GET /v1/projects/{projectId}/recommendations/{recId}/artifacts` → `{ items: [ArtifactSummary], allowedTypes, perMonth, remainingThisMonth }` (every version, newest first per type; null counts when the plan has no limit).
- `GET /v1/projects/{projectId}/artifacts/{artifactId}` → `ArtifactDetail` (content, editedContent, sources[], status, failure reason, version, cost).
- `PATCH /v1/projects/{projectId}/artifacts/{artifactId}` `{ editedContent }` → detail (`null` clears the edit); 409 `reason=not_ready` unless ready; 422 above 64,000 characters.
- `POST /v1/projects/{projectId}/artifacts/{artifactId}/regenerate` → 202 new version (counts against the limit).
- Record names prefixed `Artifact…` (unique springdoc schema names).

## Web

- Recommendation detail: "Generate" section listing allowed types, `remainingThisMonth`, existing artifacts with status chips; Free/Starter see the plan note instead of buttons.
- `/projects/[id]/artifacts/[artifactId]`: polls while `generating` (live region), renders brief as headed sections, FAQ as a list, schema as code; Edit (textarea per field or JSON editor), Copy (text or `<script type="application/ld+json">`), Regenerate, Sources (own and third-party links).
- All strings in `packages/i18n` (EN, DE, FR, ES); axe clean in both themes.
- Both appear only while the web's `ARTIFACTS_ENABLED=true` (same switch name as core), so production shows nothing until the owner turns artifacts on in both apps.
- Sources are numbered (own site, then cited pages, then AI answers) and each claim shows its numbers; FAQ edits are per question, brief and schema edits are JSON (schema: the JSON-LD must parse before saving).

## Data model

Flyway `V13__rag_artifacts.sql`:

```sql
index_page(id, account_id, project_id, url, kind ('own'|'cited'), locale, status ('pending'|'indexed'|'skipped'|'failed'),
  reason, content_hash, fetched_at, lease_until, attempts, created_at,
  UNIQUE (project_id, url))

rag_chunk(id, account_id, project_id, page_id → index_page, locale, ord, heading, text,
  tsv tsvector,               -- to_tsvector(regconfig per locale: english|german|french|spanish)
  embedding vector(1536), embedding_model, created_at)
  INDEX hnsw (embedding vector_cosine_ops) · GIN (tsv) · (account_id, project_id, locale)

rag_embedding_call(id, account_id, project_id, model, input_tokens, cost_chf numeric(12,6), price_version, latency_ms, outcome, created_at)

artifact(id, account_id, project_id, recommendation_id, type ('brief'|'faq'|'schema'), locale,
  status ('generating'|'ready'|'failed'), reason, version int, lease_until, attempts,
  content jsonb, edited_content jsonb, sources jsonb,
  model, input_tokens, output_tokens, cost_chf numeric(12,6), counted boolean, created_at, updated_at)
  UNIQUE INDEX (recommendation_id, type) WHERE status = 'generating'     -- REQ-19
```

Monthly usage = `count(*) FROM artifact WHERE account_id = ? AND (counted OR status = 'generating') AND created_at >= month start` (a request being written holds its place; a failure frees it)
(REQ-17). Every query filters by `account_id` (NFR-05).

## Error handling and idempotency

- Index and artifact work both use the ADR-0004 pattern: claim with `FOR UPDATE SKIP LOCKED`, lease, retry with backoff, 3 attempts.
- A page that fails to fetch is `failed` with a reason and retried at the next refresh; it never blocks the scan or the score.
- Generation: grounding failure → one retry inside `ArtifactGenerator` with the violations listed; second failure → `failed`, `counted = false` (REQ-11).
- Budget guard: new default methods `BudgetGuard.allowArtifact(accountId)` (checked at request time) and `allowIndexing(accountId)` (indexing defers when refused), allow-all until `budget-guard-backoffice` lands.

## Cost and limits

- Embeddings: a 40-page site is about 120 chunks × 450 tokens ≈ 54k tokens, under CHF 0.01 with a small model; unchanged pages cost nothing (REQ-5).
- Generation: one Sonnet call, input ≤ 8 chunks × 600 tokens + evidence ≈ 7k tokens, output ≤ 2k tokens ≈ CHF 0.05–0.08; target ≤ CHF 0.10 (REQ-18), measured per artifact.
- `artifactsPerMonth` already exists in `plans.json` (Free 0, Starter 0, Pro 50, Premium 200, Enterprise null). Beta invitees get the `beta` plan through `PLAN_GRANTS` (Starter limits + 10 artifacts a month, not self-serve; owner decision 2026-12-05).

## Testing strategy

- **Unit**: Chunker (sections, merge/split, language), robots.txt parser, RRF fusion, `GroundingCheck` (unknown ids, JSON-LD types and facts, 12-word overlap), recommendation-type mapping, monthly limit arithmetic.
- **Integration** (Testcontainers pgvector): index idempotency and hash-skip; hybrid retrieval returns own + cited per locale; account isolation; worker claim under two concurrent pollers; scripted adapter for generator success, invalid output, grounding retry and failure (not counted).
- **Eval**: T2 retrieval eval (recall@8) gates the embedding model; a 12-artifact rubric (grounded, specific, correct language, valid schema) scored on rideflumserberg.ch before the beta.
- **Contract**: regenerated `packages/api-contract`; unique schema names test.
- **E2E**: seeded recommendation → generate (scripted provider) → view, edit, copy, regenerate; axe in both themes.
