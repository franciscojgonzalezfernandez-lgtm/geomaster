# Web audit — Design

Implements: REQ-1..REQ-11  ·  Constrained by: ADR-0003, ADR-0004, ADR-0005, ADR-0016

## Overview

A small deterministic auditor in `apps/core` (`com.geomaster.core.audit`). It reuses the RAG crawler's `GuardedFetcher` and `RobotsTxt` and makes at most four requests: `/robots.txt`, `/` (home), `/llms.txt`, `/sitemap.xml` (only when `robots.txt` lists none). The checks are pure functions over those responses, so almost everything is unit-tested without the network.

```
AuditWorker sweep (5 min) ──queue if stale──▶ web_audit (queued)
AuditWorker (SKIP LOCKED) ──▶ WebAuditor.fetch ──▶ AuditChecks.evaluate ──▶ web_audit (done | failed)
ScoreSnapshotJob ──latest done audit──▶ T
CandidateDetector ──failed/partial checks──▶ technical recommendations
```

## Components and interfaces

- `RobotsTxt.parse(text, product)`: the existing parser, for any product token (the RAG crawler keeps `geomaster-rag`).
- `AuditInput` record: robots status/body, home final URL/status/body, llms.txt status/type/body, sitemap status/type, measured locales.
- `AuditChecks` (pure): `evaluate(AuditInput) → AuditResult { score, checks: List<Check{id, weight, result, fraction, evidence}> }`, version `audit-1`. Visible text = HTML without `script`, `style`, `noscript`, `template`, tags and entities, words split on whitespace. JSON-LD blocks parsed with Jackson; `@graph` and arrays walked for `@type`. `hreflang` read from `<link rel="alternate" hreflang="…">` (language prefix compared, `x-default` ignored).
- `WebAuditor`: performs the fetches with `GuardedFetcher` (host on the project domain, 512 KB cap for HTML, 64 KB for text files) and builds `AuditInput`.
- `AuditRepository` + `AuditWorker`: queue in `web_audit`, lease, retries; scheduled like the index worker.
- API: `GET /v1/projects/{id}/audit` (latest done + latest attempt status), `POST /v1/projects/{id}/audit` (re-run, 202 or 409 `already_active` / 429 `too_soon`). Contract regenerated.
- Web: "Technical" card on the project overview (score, checks with icons and evidence, re-run), strings in `packages/i18n`.

## Data model

`V19__web_audit.sql`:

```sql
web_audit (id, account_id, project_id, status queued|running|done|failed, reason, attempts,
           next_attempt_at, locked_until, version, score numeric(5,2), checks jsonb,
           created_at, finished_at)
-- one queued/running audit per project; index (account_id, project_id, finished_at DESC) WHERE status='done'
```

Tenant-owned: `account_id` + composite FK to `project`.

## Error handling and idempotency

Fetch errors of `robots.txt`, `llms.txt` and the sitemap are findings, not failures (a 5xx `robots.txt` means every bot is blocked, RFC 9309). Only an unreachable home page fails the audit (REQ-4); it is retried up to 3 times with backoff, then stored as `failed`. The unique partial index keeps one active audit per project.

## Cost and limits

No LLM; ≤ 4 HTTP requests per audit; one audit per project per week plus user re-runs throttled to one per 10 minutes.

## Testing strategy

- `AuditChecksTest`: each check pass/partial/fail/not applicable from fixture HTML and robots files (EN/DE sites, `@graph`, blocked `GPTBot` only, JS-only shell).
- `RobotsTxtTest`: product-token overload.
- `WebAuditorTest`: fake fetcher, request count ≤ 5, failed home → failed audit.
- Testcontainers: queue/claim/retry, one active per project, score snapshot uses T (`geo-1`), technical candidates.
