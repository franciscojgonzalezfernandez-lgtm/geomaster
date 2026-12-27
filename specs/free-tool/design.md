# Free tool — Design

Implements: REQ-1..REQ-16  ·  Constrained by: ADR-0005, ADR-0007, ADR-0015, ADR-0016, ADR-0017

## Overview

Web owns the page, Turnstile and the visitor's IP; core owns the limits, the provider calls and the result.

```
landing form ──▶ server action (web): Turnstile siteverify, client key = HMAC(IP)
                   └─▶ POST /v1/free-checks (core): reuse 24 h? limits? guard? ─▶ row `queued`
                         └─▶ virtual thread: SiteReader ─▶ question ─▶ engine + search ─▶ extractor ─▶ `done`
result page /<locale>/check/result/<id> ──polls──▶ GET /v1/free-checks/{id}
```

## Components and interfaces

- **`FreeCheckRepository`, `FreeChecks` (T1, core)**: `start(request)` returns the reusable check, a new one or a
  refusal (`client_limit`, `domain_limit`, `daily_limit`, `free_tool_paused`), decided in one transaction.
- **`FreeQuestionWriter` (T2)**: one structured call with the cheap model: brand, category and one question. The
  home page goes in as an untrusted document. A question that names the brand or the domain is rejected.
- **`FreeCheckRunner` (T3)**: runs the steps on a virtual thread. It uses the scan's provider adapters,
  `Extractor` and brand normaliser; the answer is stored in `llm_call`, so its cost is counted once with the rest.
- **API (T4)**: `POST /v1/free-checks`, `GET /v1/free-checks/{id}`. The service token carries scope `free_tool` and no
  account; the filter lets it reach these two paths only.
- **Web (T5, T6)**: `/<locale>/check/<engine>` for the landings and `/<locale>/check/result/<id>` for results.
  Env: `NEXT_PUBLIC_FREE_TOOL` (`true` publishes the landings; read at build), `NEXT_PUBLIC_TURNSTILE_SITE_KEY`, `TURNSTILE_SECRET_KEY`.
  The server also checks the token's action and hostname. The client key is an HMAC with `BETTER_AUTH_SECRET`. Cloudflare's published test keys are used in local runs and CI.

- **Result email (T7)**: after the response, the server action asks core every 5 s until the check ends (at most 120 s) and
  sends the verdict, the question and the brands with a link. The literal answer stays on the page: a Gemini answer may only be
  shown with Google's suggestions. One idempotency key per check and address. A failed check sends nothing.

## Data model

`free_check` (V21): domain, engine, locale, country, status, fail reason, brand, category, question, `llm_call_id`,
result (`jsonb`: brands with position), own cost (question + extraction), client key, timestamps. It belongs to no account.

## Error handling and idempotency

- Starting takes one transaction-level advisory lock, so parallel requests cannot pass a limit together, and a
  double click gets the same check through the 24 h reuse.
- There is no queue and no retry: a visitor is waiting. A check still open after 90 s (core restarted, provider
  slow) reads as failed, and a failed check is never reused.
- Old client keys and checks are removed inside `start`, so no timer wakes the database (idle-database).

## Cost and limits

About CHF 0.07 per check (PRD). 40 checks a day bound the worst month to about CHF 84; the budget guard pauses the
tool earlier if the forecast needs it. Reused checks are free.

## Testing strategy (tests, evals, Lighthouse where relevant)

Limits, reuse, concurrency and cleanup against Postgres; the runner with `FakeAdapter`; e2e with Turnstile's test keys and
a seeded result, with axe; Lighthouse CI on one landing per engine.
