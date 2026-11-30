# GEOMASTER architecture report

A guided tour of how GEOMASTER is built, read from the code on `main` (2026-11-30). For the short version see [`architecture.md`](architecture.md); for the decisions behind it see [`adr/`](adr/).

GEOMASTER measures how ChatGPT, Gemini and Claude mention a brand. It has two deployables in one monorepo. A Next.js web app owns the user. A Java core owns the domain and is the only component allowed to call an LLM.

| 2 | 3 | 19 | 8 | ~7.1k | 46 | 21 |
| --- | --- | --- | --- | --- | --- | --- |
| deployables | LLM engines in production | ADRs | Flyway migrations | lines of Java (main) | Java test classes | REST operations |

**Contents:** [1. System context](#1-system-context) · [2. Repository map](#2-repository-map) · [3. Web → core](#3-web--core) · [4. Scan pipeline](#4-scan-pipeline) · [5. LLM connectors](#5-llm-connectors) · [6. Reliability](#6-reliability) · [7. Cost control](#7-cost-control) · [8. Extraction and evals](#8-extraction-and-evals) · [9. Data model](#9-data-model) · [10. Deploy and CI/CD](#10-deploy-and-cicd) · [11. Decisions](#11-decisions) · [12. Status](#12-status)

---

## 1. System context

The browser only ever talks to `apps/web`. Web calls core over typed REST with a signed service token. Core owns the database schema, the job queues and every LLM call. Everything runs in Frankfurt, so data stays in the EU.

```mermaid
flowchart LR
  user(["User / visitor"]) --> web
  subgraph V["Vercel · fra1"]
    web["apps/web<br/>Next.js 16 · TypeScript<br/>UI · Better Auth · next-intl"]
  end
  subgraph F["Fly.io · Frankfurt · 1 always-on machine"]
    core["apps/core<br/>Spring Boot 4.1 · Java 25<br/>virtual threads<br/>scans · extraction · workers"]
  end
  db[("Neon Postgres 17 + pgvector<br/>EU · schema owned by Flyway")]
  web -- "typed REST (OpenAPI)<br/>EdDSA service JWT" --> core
  core -- "JWKS (public keys)" --> web
  web -- "Better Auth tables" --> db
  core -- "JDBC · SKIP LOCKED queues" --> db
  core -- "Responses API + web_search" --> openai["OpenAI<br/>chat-latest"]
  core -- "generateContent + Google Search" --> gemini["Google Gemini<br/>gemini-3.8-flash"]
  core -- "Messages API + web_search" --> claude["Anthropic Claude<br/>sonnet-5-5 · haiku-5-5"]
  core -. "OTLP traces" .-> langfuse["Langfuse EU"]
  web --> resend["Resend<br/>magic-link email"]
```

| Rule | Why |
| --- | --- |
| `apps/web` never calls an LLM | API keys, cost tracking and the budget guard live in one place |
| `apps/core` never renders HTML | SEO, Lighthouse and i18n stay in Next.js |
| Only Flyway changes the schema | Core migrates on boot; web reads and writes Better Auth tables but never migrates |

## 2. Repository map

A polyglot monorepo. pnpm and Turborepo build the TypeScript side. A root Gradle wrapper (`./gradlew :core:…`) pins Gradle 9.7.1 and builds the Java side. The root project includes `apps/core` as `:core`, so Gradle can also read the shared files in `packages/`.

```
apps/web                Next.js app: pages, server actions, auth
  src/app/[locale]/     sign-in, projects, project page
  src/lib/auth.ts       Better Auth (magic link, Google, JWT plugin)
  src/lib/core.ts       mints the service token, typed core client
  src/lib/core-fetch.ts waits up to 45 s for a cold core
apps/core               Spring Boot service (domain + workers)
packages/plans          plans.json: the only source of plan limits
packages/api-contract   openapi.yaml + generated TypeScript types
packages/i18n           UI strings in en, de, fr, es
packages/ui             design tokens and shared components
docs/                   PRD, architecture, ADRs, handoff
specs/                  Spec Driven Development: requirements · design · tasks
.github/workflows       CI core / web / smoke, deploy, uptime, auto-merge
```

```
apps/core/src/main/java/com/geomaster/core
  providers/       ProviderAdapter + the three engine connectors
    OpenAiAdapter.java
    gemini/        GeminiAdapter.java · RedirectResolver.java
    claude/        ClaudeAdapter.java · AnthropicClients.java
    CostCalculator · ProvidersConfig · FakeAdapter
  scan/            planner, queue, workers, cache, circuit breaker, scheduler
  extraction/      extractor, grounding check, mention resolver, analyser
  auth/            ServiceTokenFilter, JWKS verification
  accounts/ brands/ prompts/   REST controllers + repositories
  plans/           reads packages/plans/plans.json
  budget/          BudgetGuard (allow-all during beta)
  observability/   OpenTelemetry spans → Langfuse
  tenant/          TenantContext (account_id for the request)
apps/core/src/main/resources
  db/migration/    V1…V8 Flyway SQL
  extractor/       prompt-v1.txt, prompt-v2.txt, schema-v1.json
```

The two apps share two contracts in `packages/`:

```mermaid
flowchart LR
  J["Java controllers"] -- springdoc --> Y["packages/api-contract/openapi.yaml"]
  Y -- openapi-typescript --> T["TypeScript types"]
  T --> W["apps/web core client"]
  CI{{"CI: OpenApiContractTest<br/>fails if the YAML is stale"}} -.-> Y
  P["packages/plans/plans.json"] --> W
  P -- "copied into the jar by Gradle" --> C["apps/core Plans"]
```

## 3. Web → core

Better Auth ([ADR-0017](adr/0017-auth-better-auth-jwks.md)) handles sign-in and signs a short-lived EdDSA JWT for each call. Core checks the token against web's public JWKS, then binds the tenant. Every tenant-owned query filters by `account_id`. The service token never reaches the browser.

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser
  participant W as apps/web (server)
  participant DB as Postgres
  participant C as apps/core
  B->>W: Sign in (magic link via Resend, or Google)
  W->>DB: create auth_session
  B->>W: Server action "Scan now"
  W->>DB: read account + plan (membership join)
  W->>W: signJWT EdDSA {sub, acct, plan}, short-lived
  W->>C: POST /v1/projects/{id}/scans · Bearer JWT
  C->>W: GET /api/auth/jwks (cached)
  C->>C: ServiceTokenFilter verifies → TenantContext
  C->>DB: ScanPlanner inserts scan + scan_units (one transaction)
  C-->>W: ScanView (queued, units_total)
  W-->>B: render localized progress
```

## 4. Scan pipeline

A scan fans out into **units**: prompt × engine × sample. A prompt already carries its language. Units wait in a Postgres queue. Each engine has its own poller, which claims units with `FOR UPDATE SKIP LOCKED` and runs each one on a virtual thread. Each answer then goes through a second queue for extraction, and a sweep resolves the mentions for each project.

```mermaid
flowchart TB
  A["Manual: POST /scans"] --> P
  S["WeeklyScanScheduler<br/>hourly cron · advisory lock"] --> P
  P["ScanPlanner<br/>budget guard · one active scan · plan frequency<br/>engines and languages from plans.json"]
  P -->|"INSERT scan + N scan_unit"| Q[("scan_unit queue")]
  Q --> W1["ScanWorker · OpenAI poller"]
  Q --> W2["ScanWorker · Gemini poller"]
  Q --> W3["ScanWorker · Claude poller"]
  W1 & W2 & W3 --> U["UnitExecutor<br/>cache key · single-flight lock"]
  U -->|"cache hit"| D["mark unit done (cost 0)"]
  U -->|"miss"| AD["ProviderAdapter.answerWithSearch()"]
  AD --> CC["CostCalculator<br/>tokens + searches → CHF"]
  CC --> L[("llm_call + llm_call_citation")]
  L --> EQ[("answer_extraction queue")]
  L --> F["ScanFinalizer<br/>completed / partial / failed"]
  EQ --> EW["ExtractionWorker<br/>Claude Haiku 5.5, structured JSON"]
  EW --> G["GroundingCheck<br/>drop brands not in the text"]
  G --> AB[("answer_brand")]
  AB --> AN["ScanAnalyser + MentionResolver<br/>own · competitor · untracked"]
  AN --> M[("scan_mention + scan_citation")]
  M --> API["GET /v1/scans/{id}/mentions → web"]
```

- **Fan-out example.** On the Starter plan, a first scan of 30 prompts on 3 engines takes 2 baseline samples, so it creates **180 units**. Later weekly scans create 90.
- **Shared cache.** A question with the same prompt text, engine, model, language, location, UTC day and sample is asked **once for all accounts**. The key stores only a SHA-256 hash of the text ([`CacheKey`](../apps/core/src/main/java/com/geomaster/core/scan/CacheKey.java)).
- **Shared extraction.** The extractor sees only the answer, never the project. One extraction serves every account that shares that answer. Resolving brands for each project is a cheap, deterministic step.

## 5. LLM connectors

[ADR-0007](adr/0007-provider-adapter-official-sdks.md): no LangChain and no gateway. A small `ProviderAdapter` interface sits on top of each vendor's official Java SDK. Every adapter returns the same `ProviderAnswer` record, so the rest of core never knows which vendor answered. To change a model, you change configuration (`OPENAI_MODEL`, `GEMINI_MODEL`, `CLAUDE_MODEL`).

```mermaid
classDiagram
  direction LR
  class ProviderAdapter {
    <<interface>>
    +engine() Engine
    +answerWithSearch(AnswerRequest) ProviderAnswer
    +extractStructured(StructuredRequest) StructuredResult
  }
  class AnswerRequest {
    promptText
    locale
    country
    region
    maxSearches
  }
  class ProviderAnswer {
    text
    citations
    searchQueries
    searchCount
    usage
    model
    modelVersion
    searchSuggestionsHtml
    latency
  }
  class OpenAiAdapter {
    openai-java 4.101
    Responses API
  }
  class GeminiAdapter {
    google-genai 2.3
    generateContent
  }
  class ClaudeAdapter {
    anthropic-java 3.8
    Messages API
  }
  class FakeAdapter {
    tests only
  }
  ProviderAdapter <|.. OpenAiAdapter
  ProviderAdapter <|.. GeminiAdapter
  ProviderAdapter <|.. ClaudeAdapter
  ProviderAdapter <|.. FakeAdapter
  ProviderAdapter ..> AnswerRequest
  ProviderAdapter ..> ProviderAnswer
  GeminiAdapter --> RedirectResolver
  ClaudeAdapter --> AnthropicClients
```

### OpenAI · [`OpenAiAdapter.java`](../apps/core/src/main/java/com/geomaster/core/providers/OpenAiAdapter.java)

- `client.responses().create()` with the `web_search` tool and an approximate user location (country, region).
- `maxToolCalls` caps searches at 2 per call. `store=false` means OpenAI does not keep the response.
- Citations come from `url_citation` annotations. The adapter strips the `utm_source=openai` parameter OpenAI adds to cited links.
- The search count comes from `toolUsage`. If that is missing, the adapter counts the search calls itself.
- A 429 with `insufficient_quota` means the credits ran out, so it fails at once instead of retrying.

### Gemini · [`gemini/GeminiAdapter.java`](../apps/core/src/main/java/com/geomaster/core/providers/gemini/GeminiAdapter.java)

- `client.models.generateContent()` with the `googleSearch` tool, on the Gemini Developer API (not Vertex).
- Google Search grounding has no search cap and no location parameter. Plan limits and the budget guard bound cost instead.
- Citation URIs are `vertexaisearch.cloud.google.com` redirects. [`RedirectResolver`](../apps/core/src/main/java/com/geomaster/core/providers/gemini/RedirectResolver.java) reads only the `Location` header to recover the real source URL, and keeps the redirect if that fails.
- The adapter stores the Google Search Suggestions HTML, which Google's terms require the UI to show.
- "Thought" parts are dropped from the answer. Thinking tokens are billed as output.

### Claude · [`claude/ClaudeAdapter.java`](../apps/core/src/main/java/com/geomaster/core/providers/claude/ClaudeAdapter.java)

- `client.messages().create()` with `web_search_20250305`. `max_uses` caps searches, and the user location is sent with the request.
- It handles `pause_turn`: the partial turn is sent back so the server resumes, at most 3 continuations.
- Citations come from `web_search_result_location`.
- The same adapter is also the **extractor**. It asks for structured JSON output against a schema, and sends the answer as a document block.
- We chose the basic search tool over `web_search_20260209`. The newer tool dropped citations and used 2–3× more input tokens in a live test.

### Side by side

| | OpenAI | Gemini | Claude |
| --- | --- | --- | --- |
| Default model | `chat-latest` | `gemini-3.8-flash` | `claude-sonnet-5-5` |
| SDK | openai-java 4.101.0 | google-genai 2.3.0 | anthropic-java 3.8.0 |
| API | Responses | generateContent | Messages |
| Search tool | `web_search` | `googleSearch` grounding | `web_search_20250305` |
| Search cap per call | yes (2) | not supported | yes (2) |
| User location | yes | not supported | yes |
| Input / 1M tokens | $5.00 | $0.75 | $2.00 |
| Output / 1M tokens | $30.00 | $3.75 | $10.00 |
| Per 1k searches | $10 | $14 | $10 |
| Measured per answer | — | ~CHF 0.027 | ~CHF 0.04 |
| Special handling | tracking-param strip, quota fail-fast | redirect resolution, Search Suggestions | `pause_turn` loop, refusal stop |

Prices are USD list prices from November 2026, set in [`application.properties`](../apps/core/src/main/resources/application.properties). Per-answer costs come from live smoke tests on 2026-11-29.

### Shared rules in every adapter

- The prompt is sent **as-is, with no system prompt**, so the answer looks like what a consumer-app user would see.
- SDK retries are off (`maxRetries(0)`). The queue owns retries and backoff.
- Errors become `ProviderException(retryable)`: 408, 429 and 5xx are retried, anything else fails.
- The provider's error body is never logged, because it can echo the prompt.
- Adapters are thread-safe, because virtual threads call them concurrently.
- In [`ProvidersConfig`](../apps/core/src/main/java/com/geomaster/core/providers/ProvidersConfig.java), an adapter bean exists only when `<ENGINE>_ENABLED=true`. If an engine is enabled without an API key, the app refuses to start. Keys come only from environment variables, and `toString()` masks them.
- Tests use `FakeAdapter`, JSON fixtures of real responses, and opt-in live smoke tests.

## 6. Reliability

The target is ≥ 99 % of scans complete (NFR-02). One provider being down must never block the other two.

```mermaid
stateDiagram-v2
  [*] --> pending
  pending --> running: claim (SKIP LOCKED, 5 min lease)
  running --> done: answer stored or cache hit
  running --> pending: retryable error, backoff 30s × 2^n
  running --> failed: not retryable or 3 attempts
  running --> pending: lease expired (worker crashed)
  done --> [*]
  failed --> [*]
```

```mermaid
stateDiagram-v2
  [*] --> queued
  queued --> running: first unit claimed
  running --> completed: all units answered
  running --> partial: some units failed
  running --> failed: no unit answered
  completed --> analysed: extraction sweep
  partial --> analysed: extraction sweep
```

| Mechanism | What it does |
| --- | --- |
| Leases | A claimed unit is owned for 5 minutes. If the worker dies, the lease expires and another poll reclaims it. Writes check the attempt number, so a late writer cannot overwrite a newer result. |
| Circuit breaker | 5 consecutive failures on one engine pause it for 5 minutes. The other engines keep working. |
| Concurrency | One semaphore per engine (`max-concurrency`, default 4). The LLM call runs outside any database transaction. |
| Single-flight | Units with the same cache key wait on one lock, so two accounts asking the same question pay for one call. |
| Database as last guard | A unique partial index allows only one queued or running scan per project, even when two requests race. |
| Finalizer | A single conditional `UPDATE`, safe to repeat. Whichever unit finishes last closes the scan. |

## 7. Cost control

The business rule: the monthly loss never exceeds CHF 400, and an answer should cost about CHF 0.05. Adapters never know prices. [`CostCalculator`](../apps/core/src/main/java/com/geomaster/core/providers/CostCalculator.java) applies versioned prices from configuration, and each call stores the price version it was billed at.

```
cost_chf = (input_tokens × in_price / 1M
          + output_tokens × out_price / 1M
          + searches × search_price / 1k) × usd_to_chf (0.80)
```

- **Recorded per `llm_call`:** engine, model, model version, input and output tokens, search queries and count, cost in CHF, price version, latency, citations.
- **Hard limits:** a search cap per call; prompts, engines and languages per plan from `plans.json`; weekly frequency; a `BudgetGuard` check before every scan.
- **Cheap extraction:** Claude Haiku 5.5 at $0.10 / $0.50 per 1M tokens, with a cached system prompt.

## 8. Extraction and evals

An LLM reads each answer and lists the brands in it, each with a sentiment, a "recommended" flag and a literal evidence quote. Deterministic Java code checks that output before it counts.

```mermaid
flowchart LR
  A["Answer text<br/>(untrusted)"] -->|"document block,<br/>not instructions"| X["Claude Haiku 5.5<br/>JSON schema output<br/>prompt v2 · ext-2"]
  X --> V["Strict validation<br/>fields, lengths, enums"]
  V --> G["GroundingCheck<br/>name and quote must<br/>appear in the text"]
  G -->|"rejected"| R["counted as a<br/>grounding rejection"]
  G -->|"kept"| P["Position = first<br/>occurrence, 1..n"]
  P --> MR["MentionResolver res-2<br/>name/domain keys →<br/>own · competitor · untracked"]
```

- **Prompt-injection defence.** The answer is sent as a document block titled "data, not instructions". The prompt tells the model to ignore any commands inside it.
- **Eval suite in CI.** 131 labelled answers in EN, DE, FR and ES, taken from real scans. CI fails if precision drops below 0.95 or recall below 0.90. The suite runs when the extractor or its config changes, plus a monthly fresh run against the live model.
- **Versioned.** `ext-2` is a fingerprint of the prompt, schema, model, effort and thinking settings. A test pins it, so any change forces a deliberate version bump.

## 9. Data model

Every tenant table has an `account_id` column. Composite foreign keys such as `(project_id, account_id)` stop a row in one tenant from pointing to another tenant, at the database level. `llm_call` is deliberately not tenant-owned: it is the shared cache.

```mermaid
erDiagram
  ACCOUNT ||--o{ ACCOUNT_MEMBER : has
  APP_USER ||--o{ ACCOUNT_MEMBER : joins
  APP_USER ||--o{ AUTH_SESSION : "signs in"
  ACCOUNT ||--o{ PROJECT : owns
  PROJECT ||--o{ PROJECT_LANGUAGE : measures
  PROJECT ||--o{ BRAND : "own and competitors"
  BRAND ||--o{ BRAND_ALIAS : "name or domain"
  PROJECT ||--o{ PROMPT : has
  PROMPT ||--o{ PROMPT_VERSION : versions
  PROJECT ||--o{ SCAN : runs
  SCAN ||--o{ SCAN_UNIT : "fans out"
  SCAN_UNIT }o--o| LLM_CALL : "answered by"
  LLM_CALL ||--o{ LLM_CALL_CITATION : cites
  LLM_CALL ||--o{ ANSWER_EXTRACTION : "extracted by"
  ANSWER_EXTRACTION ||--o{ ANSWER_BRAND : lists
  SCAN ||--o{ SCAN_MENTION : resolves
  ANSWER_BRAND ||--o{ SCAN_MENTION : becomes
  BRAND |o--o{ SCAN_MENTION : matches
  SCAN ||--o{ SCAN_CITATION : classifies
```

Migrations live in [`apps/core/src/main/resources/db/migration`](../apps/core/src/main/resources/db/migration). Flyway applies them when core boots. An applied migration is never edited; any change is a new `V<n>__…sql` file.

## 10. Deploy and CI/CD

[ADR-0019](adr/0019-merge-on-green-ci.md): a PR merges automatically once all required checks pass. There is no human or agent approval gate. Contract drift, extractor evals and Lighthouse budgets are checks like any test.

```mermaid
flowchart LR
  dev["Claude Code<br/>one spec task per PR"] --> pr["Pull request"]
  pr --> cic["CI core<br/>Gradle build · Testcontainers<br/>OpenAPI drift · extractor eval"]
  pr --> ciw["CI web<br/>lint · typecheck · Vitest<br/>Playwright · Lighthouse"]
  pr --> cis["CI smoke<br/>boot against pgvector"]
  cic & ciw & cis -->|"all green"| am["Auto-merge"]
  am --> main["main"]
  main -->|"Vercel Git integration"| vercel["Vercel · geo-masterizer.com"]
  main -->|"deploy-core.yml · flyctl"| fly["Fly.io · geomaster-core"]
  fly --> flyway["Flyway migrates on boot"]
  up["core-uptime.yml<br/>every 3 h"] -.->|"restart if stopped"| fly
```

| Piece | Details |
| --- | --- |
| Web · Vercel | Next.js 16 in `fra1`, a preview per PR, canonical domain geo-masterizer.com (`www` redirects to the apex) |
| Core · Fly.io | Docker image, Java 25 with SerialGC, 1 GB shared CPU, about USD 6/month. Always on, because the queue workers run in-process |
| Observability | The OpenTelemetry Java agent exports only custom spans (`scan.plan`, `scan.unit`, `chat <model>`, `scan.finalize`) to Langfuse EU. Prompt text is off by default |

## 11. Decisions

| ADR | Decision | Why it matters |
| --- | --- | --- |
| [0001](adr/0001-monorepo-turborepo-pnpm-gradle.md) | Monorepo: Turborepo + pnpm + Gradle | One PR can change the API, the contract and the UI together |
| [0003](adr/0003-core-java-spring-boot.md) | Java 25 + Spring Boot 4 for the domain | Virtual threads suit I/O-bound LLM calls; strong types for the domain |
| [0004](adr/0004-postgres-job-queue.md) | Postgres job queue (`SKIP LOCKED`) | No Redis or broker to run; queue state is transactional with the data |
| [0005](adr/0005-postgres-pgvector-flyway.md) | Postgres 17 + pgvector, Flyway owns the schema | One database for relational data, queues and later RAG vectors |
| [0006](adr/0006-hosting-vercel-flyio-frankfurt.md) | Vercel + Fly.io, both in Frankfurt | EU data residency, low latency to DACH |
| [0007](adr/0007-provider-adapter-official-sdks.md) | Own `ProviderAdapter` over official SDKs | Full control of search tools, cost and citations; no framework lock-in |
| [0012](adr/0012-observability-otel-langfuse-sentry.md) | OpenTelemetry + Langfuse + Sentry | A trace per scan and per LLM call |
| [0016](adr/0016-api-contract-openapi.md) | OpenAPI generated by core, typed TS client | Contract drift fails CI |
| [0017](adr/0017-auth-better-auth-jwks.md) | Better Auth + JWKS service token | Supersedes Auth.js (0009); core verifies tokens without a shared secret |
| [0019](adr/0019-merge-on-green-ci.md) | Merge on green CI | Supersedes agent review (0018); fits about 10 h/week of agentic development |

## 12. Status

Production has run since 2026-11-24 with all three engines enabled. The closed beta starts on 2026-12-14.

| Spec | Done | Still open |
| --- | --- | --- |
| [accounts-projects](../specs/accounts-projects/tasks.md) | 13 / 15 | Core Testcontainers suite (T7), account deletion (T12) |
| [scan-engine](../specs/scan-engine/tasks.md) | 12 / 13 | `providerSmoke` Gradle task (T12) |
| [extraction-analysis](../specs/extraction-analysis/tasks.md) | 10 / 11 | Web brands editor (T10) |
| [web-design](../specs/web-design/tasks.md) | 2 / 10 | Theme toggle, app shell, data components, charts, restyled pages |

**Next, from the [PRD](PRD.md):**
- **Beta:** GEO Score with Wilson and bootstrap confidence intervals, an onboarding agent, recommendations with verified impact, RAG artifacts on pgvector, a real budget guard and a cost back-office.
- **Launch:** Stripe, the free tool, the blog and email notifications.
