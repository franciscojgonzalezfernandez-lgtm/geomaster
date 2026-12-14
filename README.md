<div align="center">

# GEOMASTER

**Measure how ChatGPT, Gemini and Claude talk about your brand, then fix what they get wrong.**

A multilingual GEO (Generative Engine Optimization) SaaS for Swiss and DACH companies, built solo and AI-first:<br/>
Java 25 + Spring Boot 4 domain core, Next.js 16 web, three LLM APIs with web search, statistics you can trust.

[**geo-masterizer.com**](https://geo-masterizer.com) · [Architecture report](docs/architecture-report.md) · [ADRs](docs/adr/) · [Specs](specs/) · [PRD](docs/PRD.md)

[![CI web](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-web.yml/badge.svg)](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-web.yml)
[![CI core](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-core.yml/badge.svg)](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-core.yml)
[![CI smoke](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-smoke.yml/badge.svg)](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/ci-smoke.yml)
[![Deploy core](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/deploy-core.yml/badge.svg)](https://github.com/franciscojgonzalezfernandez-lgtm/geomaster/actions/workflows/deploy-core.yml)

![Java 25](https://img.shields.io/badge/Java-25-0a6e99?logo=openjdk&logoColor=white)
![Spring Boot 4.1](https://img.shields.io/badge/Spring_Boot-4.1-0a6e99?logo=springboot&logoColor=white)
![Next.js 16](https://img.shields.io/badge/Next.js-16-0a2430?logo=nextdotjs&logoColor=white)
![TypeScript strict](https://img.shields.io/badge/TypeScript-strict-0a6e99?logo=typescript&logoColor=white)
![Postgres 17 + pgvector](https://img.shields.io/badge/Postgres_17-pgvector-0a6e99?logo=postgresql&logoColor=white)
![OpenAI · Gemini · Claude](https://img.shields.io/badge/LLMs-OpenAI_·_Gemini_·_Claude-0a2430)
![i18n](https://img.shields.io/badge/i18n-EN_·_DE_·_FR_·_ES-0b7a43)

<br/>

<a href="https://geo-masterizer.com">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme/landing-dark.png">
    <img src="docs/assets/readme/landing.png" alt="GEOMASTER landing page: 'AI gives a different answer every time. We measure your odds.' next to a radial chart of answers from Claude, ChatGPT and Gemini" width="100%">
  </picture>
</a>

</div>

## At a glance

| 134 | 20 | 12 | 3 | 4 | 15.5k | 110+ |
| :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| merged PRs in 2 months | ADRs | feature specs | LLM APIs in production | UI and measurement languages | lines of Java | test files (JUnit, Vitest, Playwright) |

- **Live in production** since 2026-11-24 on Vercel + Fly.io + Neon, all in Frankfurt. Closed beta 2026-12-14, public launch 2027-02-15.
- **Real product, real constraints:** plans in CHF and EUR, a hard ceiling of CHF 400/month in losses, break-even at about five paying customers.
- **Built in the open with AI agents:** one spec task per PR, written decisions for everything, CI decides what merges ([how](#how-it-is-built-ai-first-spec-driven)).

> **For reviewers short on time:** look at the [architecture report](docs/architecture-report.md), one spec end to end ([extraction & analysis](specs/extraction-analysis/)), an ADR that was reversed ([0018](docs/adr/0018-automated-pr-review-auto-approval.md) → [0019](docs/adr/0019-merge-on-green-ci.md)), and the [`ProviderAdapter`](apps/core/src/main/java/com/geomaster/core/providers/ProviderAdapter.java) layer that hides three LLM vendors behind one interface.

---

## Why this exists

When someone asks an AI assistant for a recommendation, the answer names two or three brands and the decision is made right there, often without visiting a single website. A brand that is not named doesn't drop a position: it drops out of the conversation, and today it has no reliable way to find out.

Three things make this hard to measure, and they shape the whole design:

1. **Answers are not deterministic.** One query is an anecdote, not a data point. GEOMASTER treats every answer as a sample and publishes every metric with a 95 % confidence interval.
2. **Visibility depends on language and place.** In Switzerland the same business competes in DE, FR and EN. Language, country and region are parameters of every measurement, not an afterthought.
3. **Knowing is not enough.** Each recommendation comes with literal evidence, a range of potential points (not an optimistic ceiling), and a before/after check on the prompts it affects.

<details>
<summary><b>Why I am building it</b> (four goals, one project)</summary>

<br/>

| Goal | What it means in practice |
| --- | --- |
| **Use it myself** | GEO is the new SEO: being named in AI answers matters as much as ranking on Google. My first customer is my own snowboard school, [rideflumserberg.ch](https://rideflumserberg.ch) (baseline mention rate 20 %, September 2026), and every feature is tested on it first. |
| **Use it for my freelance clients** | As a freelance consultant I need to diagnose clients' AI visibility and prove that my work improved it, with numbers and literal evidence instead of screenshots of one chat. |
| **Monetize a growing need** | More and more buying decisions start in an AI assistant, and Swiss/DACH SMEs have no affordable, multilingual tool to measure it. GEOMASTER is a real SaaS with plans in CHF and a hard break-even target, not a demo. |
| **Learn, as an academic project** | Two things I wanted to master: handling **uncertain, non-deterministic results** with proper statistics (sampling, confidence intervals, minimum sample sizes, versioned measurements), and working in depth with the **three most widely used LLM APIs: OpenAI, Gemini and Claude**, including their web search and grounding tools, structured output, pricing and failure modes, behind one provider layer. |

</details>

## The product

### Dashboard: every number carries its range

Real production data for [gf-snowball-effect.ch](https://gf-snowball-effect.ch), the author's own consultancy: one scan of 90 prompts in German, English and Spanish across ChatGPT, Gemini and Claude, 540 answers in total. Light and dark themes follow your GitHub setting.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme/app-overview-dark.jpg">
  <img src="docs/assets/readme/app-overview.jpg" alt="Project overview for gf-snowball-effect.ch: filters by engine, language, topic and period; GEO Score 48.9 with a 95% confidence interval of 46.4 to 52, based on 540 answers from the last scan" width="100%">
</picture>

<table>
  <tr>
    <td width="50%"><img src="docs/assets/readme/app-scan.jpg" alt="Completed scan: 540 of 540 answers, CHF 30.96, 180 of 180 answers each for ChatGPT, Gemini and Claude"></td>
    <td width="50%"><img src="docs/assets/readme/app-axes.jpg" alt="Five axes with interval whiskers: Presence 9.8 (7.6 to 12.6), Prominence 99.6, Share of voice 100, Authority 4.5 (2.9 to 6.9), Technical pending site audit"></td>
  </tr>
  <tr>
    <td><sub><b>Every scan has a real cost.</b> 540 answers in 3 engines × 3 languages, with web search on, and the measured spend in CHF from tokens and searches on every call.</sub></td>
    <td><sub><b>Five axes, each with its interval.</b> The brand is named first when it appears (prominence 99.6), but appears in only ~10 % of answers. That gap is what the recommendations attack.</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/assets/readme/app-recommendations.jpg" alt="Recommended actions ranked by potential points, each with impact, effort, confidence, measured language, number of affected answers and a points range such as +0.5 to +2"></td>
    <td width="50%"><img src="docs/assets/readme/app-recommendation-detail.jpg" alt="Recommendation detail: why it matters, where to start, assumptions, and literal quotes from Gemini and Claude answers as evidence"></td>
  </tr>
  <tr>
    <td><sub><b>Recommendations</b> ranked by a range of potential points (never a single optimistic number), with impact, effort, confidence and the answers they affect. Marked done → the next scan verifies the impact.</sub></td>
    <td><sub><b>Literal evidence.</b> Each recommendation quotes what the AI engines actually answered, in the language they answered in, so the advice can be checked.</sub></td>
  </tr>
</table>

<details>
<summary><b>Design system:</b> the trend chart, scan progress and dot matrices on synthetic data</summary>

<br/>

The trend line needs at least two scans, so this gallery shows it with demo data: the GEO Score outlook with its 95 % band, a marker where the extractor version changed, and a projection if open actions land.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/readme/design-system-dark.png">
  <img src="docs/assets/readme/design-system.png" alt="GEOMASTER dashboard components on synthetic data: scan progress per engine, GEO Score outlook chart with 95% confidence band and projection, GEO Score 32 with CI 26 to 38, five axes with interval whiskers, answers per engine as dot matrices" width="100%">
</picture>

<sub>Live gallery: [geo-masterizer.com/en/design](https://geo-masterizer.com/en/design).</sub>

</details>

### Public site: pricing from one source of truth, four languages

<table>
  <tr>
    <td width="50%"><img src="docs/assets/readme/pricing.png" alt="Pricing page with Free, Starter CHF 59, Pro CHF 169 and Premium CHF 690 plans, monthly/yearly and CHF/EUR switches"></td>
    <td width="50%"><img src="docs/assets/readme/compare.png" alt="Comparison page GEOMASTER vs GenScore with a dated, sourced feature table"></td>
  </tr>
  <tr>
    <td><sub><b>Pricing</b> is rendered from <a href="packages/plans/plans.json"><code>plans.json</code></a>, the same file core reads to enforce limits. CHF/EUR, monthly/yearly, early-bird.</sub></td>
    <td><sub><b>Comparison pages</b> against named tools, dated and sourced, in four languages, with JSON-LD. Part of a 12-post blog (48 MDX files) with RSS and <code>llms.txt</code>.</sub></td>
  </tr>
</table>

<p align="center">
  <img src="docs/assets/readme/landing-de-mobile.png" alt="German landing page on a phone" width="300"><br/>
  <sub>German landing on mobile. Lighthouse ≥ 90 on every public page is a CI check, mobile and desktop.</sub>
</p>

## How it works

<img src="docs/assets/readme/scan-pipeline.svg" alt="The loop: onboard, plan, scan, extract, score, recommend, generate, then verify on the next scan" width="100%">

### The GEO Score

A weighted average of five axes, computed over a rolling window of the last four weekly scans:

```
GEO = 0.35·Presence + 0.20·Prominence + 0.20·Share of voice + 0.15·Authority + 0.10·Technical
```

| Axis | What it measures |
| --- | --- |
| Presence | Answers that mention the brand ÷ all answers |
| Prominence | How early the brand is named: mean of max(0, 1 − (position − 1) ÷ 5) |
| Share of voice | Brand mentions ÷ mentions of brand + competitors |
| Authority | Answers citing the brand's own domain ÷ answers with citations |
| Technical | Weighted site audit: AI bots in robots.txt, `llms.txt`, structured data, sitemap, `hreflang`, content without JavaScript |

**Statistical rules:** Wilson intervals for proportions, bootstrap for the composite score. Any breakdown with fewer than 30 answers shows "insufficient data" instead of a number. Each scan stores the formula, extractor and model versions, so a version change is visible in the trend line. Every number links back to the literal answers behind it.

The rolling window is a deliberate cost trade-off: four weekly scans give repeated samples, and therefore intervals, without multiplying API calls.

## Architecture

Two deployables in one monorepo. **`apps/web`** (Next.js) owns UI, auth, billing and content. **`apps/core`** (Java + Spring Boot) owns the domain: scans, extraction, scoring, agents and RAG. They share a Postgres database (schema owned by core), an OpenAPI contract and a single plan-limits file.

<img src="docs/assets/readme/architecture.svg" alt="System architecture: user to apps/web on Vercel, typed REST with EdDSA JWT to apps/core on Fly.io, core calls OpenAI, Gemini and Claude, both read Neon Postgres with pgvector, traces to Langfuse, shared packages for plans, API contract, i18n and UI" width="100%">

> 📐 **[Full architecture report](docs/architecture-report.md):** system context, the scan pipeline end to end, the OpenAI, Gemini and Claude connectors side by side, reliability, cost, extraction and evals, data model and CI/CD, with a diagram for each.

<details>
<summary><b>Life of a scan</b> (sequence diagram)</summary>

```mermaid
sequenceDiagram
  participant W as Web
  participant C as Core API
  participant Q as Postgres queue
  participant SW as ScanWorker
  participant P as ProviderAdapter
  participant EW as ExtractionWorker
  W->>C: POST /v1/scans (service token)
  C->>C: ScanPlanner: plan limits, budget hook, response cache
  C->>Q: insert scan_units (idempotent keys)
  SW->>Q: claim unit (FOR UPDATE SKIP LOCKED, lease)
  SW->>P: ask engine (per-provider semaphore, circuit breaker)
  P-->>SW: answer, citations, tokens, searches, cost
  SW->>Q: store answer + llm_call, enqueue extraction
  EW->>Q: claim extraction
  EW->>P: extractStructured (schema v1, pinned version)
  EW->>Q: brands, positions, sentiment, URLs
  C->>C: ScanFinalizer: scan complete
```

</details>

### Boundaries (enforced, not suggested)

| Rule | Why |
| --- | --- |
| Only `apps/core` calls LLM providers | One place for cost tracking, budget guard and model portability |
| Only Flyway migrations in core change the schema | One schema owner, no migration races between two apps |
| `apps/core` never renders HTML | Lighthouse, SEO and i18n stay in one place (web) |
| Plan limits live only in [`packages/plans/plans.json`](packages/plans/plans.json) | One source of truth for product, pricing page and core |
| Core API changes regenerate `packages/api-contract` in the same PR | CI fails on contract drift |
| Every tenant-owned query filters by `account_id` | Isolation between customers is structural, not a convention |

## Engineering highlights

- **Three LLM vendors, one interface.** An own `ProviderAdapter` over the official SDKs (OpenAI Responses + `web_search`, Gemini + Google Search grounding, Claude + web search). Switching models is configuration; every call records provider, model, version, tokens, searches and real cost.
- **Idempotent, retry-safe scan units.** A partial scan completes on retry without re-asking what it already has.
- **A job queue in Postgres** (`FOR UPDATE SKIP LOCKED` with leases), no Kafka or Redis: one less service to run and pay for.
- **Resilience per provider.** Per-engine concurrency semaphores and a circuit breaker: one provider down never blocks the other two.
- **Cross-account response cache.** The same prompt, engine, language, location and day runs once, even when several accounts track it.
- **Extractor evals as a CI gate:** precision ≥ 95 %, recall ≥ 90 % on 131 labelled answers in four languages; the prompt, schema, model and parameters form a fingerprint pinned by a test.
- **Budget guard.** Every scan is planned through a `BudgetGuard` hook: if the monthly forecast exceeds the loss ceiling, pause the free tool first, then new free scans, never paid scans.
- **Tenant isolation** through a `TenantContext` populated from a verified EdDSA service token; every repository query is scoped by `account_id`.
- **Weekly scheduler** with a Postgres advisory lock, safe with more than one instance.
- **Tests:** JUnit + Testcontainers (real Postgres + pgvector) in core, Vitest and Playwright in web, plus a smoke job that boots core against an ephemeral database and runs Lighthouse on the web.

<details>
<summary><b>Key decisions and why</b> (ADR index)</summary>

<br/>

All decisions are recorded as ADRs in [`docs/adr/`](docs/adr/). The ones that shape the system most:

| Decision | Reason | ADR |
| --- | --- | --- |
| **Java 25 + Spring Boot 4 core, Next.js web** | The domain (queues, retries, statistics, agents) suits a typed, long-running JVM service with virtual threads; the web stays on the best SSR/i18n/SEO stack. Polyglot on purpose. | [0003](docs/adr/0003-core-java-spring-boot.md), [0002](docs/adr/0002-web-nextjs-static-first-i18n.md) |
| **Polyglot monorepo: pnpm + Turborepo + Gradle** | One PR can change the API, the contract and the UI together; shared plan limits and i18n. | [0001](docs/adr/0001-monorepo-turborepo-pnpm-gradle.md) |
| **Job queue in Postgres (`SKIP LOCKED`), no Kafka or Redis** | The business has a hard ceiling of CHF 400/month in losses. Postgres already gives transactional, retry-safe claims with leases; one less service to run and pay for. | [0004](docs/adr/0004-postgres-job-queue.md) |
| **Postgres 17 + pgvector, Flyway owns the schema** | RAG vectors live next to the tenant data they belong to, with the same isolation and backups; hybrid retrieval without a separate vector DB. | [0005](docs/adr/0005-postgres-pgvector-flyway.md), [0008](docs/adr/0008-rag-pgvector-hybrid-retrieval.md) |
| **Own `ProviderAdapter` over official SDKs** | No LLM framework lock-in. Switching models is configuration; every call records provider, model, version, tokens, searches and real cost. | [0007](docs/adr/0007-provider-adapter-official-sdks.md) |
| **Better Auth in web, EdDSA JWT + JWKS to core** | Core trusts short-lived signed tokens it verifies against web's public keys; no shared secret, no session lookup across services. SSO-ready for Enterprise. | [0017](docs/adr/0017-auth-better-auth-jwks.md) |
| **OpenAPI generated by core, typed client in web** | The Java code is the contract; TypeScript types are generated, and drift fails CI. | [0016](docs/adr/0016-api-contract-openapi.md) |
| **Vercel + Fly.io, both in Frankfurt; Neon Postgres in the EU** | Data stays in the EU for Swiss nDSG and GDPR; low latency between web, core and database. | [0006](docs/adr/0006-hosting-vercel-flyio-frankfurt.md) |
| **OpenTelemetry → Langfuse, no prompt text by default** | Traces per scan and per LLM call with cost; customer content is not exported unless explicitly enabled. | [0012](docs/adr/0012-observability-otel-langfuse-sentry.md) |
| **Fast boot: AOT cache + OTel SDK** | Core boots fast enough to survive cold starts on a small machine. | [0020](docs/adr/0020-core-fast-boot-aot-cache-otel-sdk.md) |
| **Merge on green CI** | Solo developer at ~10 h/week: CI (tests, contract drift, Lighthouse, evals) is the gate. An earlier agent-review gate was tried and dropped. | [0019](docs/adr/0019-merge-on-green-ci.md) (supersedes [0018](docs/adr/0018-automated-pr-review-auto-approval.md)) |

</details>

<details>
<summary><b>In production and integrations</b></summary>

<br/>

| Piece | Where | How it deploys |
| --- | --- | --- |
| Web | Vercel, https://geo-masterizer.com, functions in `fra1` | Vercel GitHub integration on push to `main`; preview per PR |
| Core | Fly.io `geomaster-core`, Frankfurt, shared-cpu-1x 1 GB (workers poll the queue in-process) | [`deploy-core.yml`](.github/workflows/deploy-core.yml) on push to `main` |
| Database | Neon Postgres 17 (EU). Web uses the pooled URL; core uses direct JDBC. Flyway migrates on core boot | — |
| Traces | Langfuse EU over OTLP. Spans: `scan.plan`, `scan.unit`, `chat <model>`, `scan.finalize` | — |
| Secrets | Vercel env and `fly secrets` only; never in the repo | — |

Fixed infrastructure costs are about CHF 100/month, which is the point: break-even at roughly five paying customers.

| Integration | What it does | Status |
| --- | --- | --- |
| **OpenAI Responses API** + `web_search` | Measures ChatGPT answers with user location and a hard cap on searches per call | ✅ live |
| **Gemini** + Google Search grounding | Measures Gemini answers; resolves grounding redirects to source URLs; stores the Google Search Suggestions Google requires | ✅ live |
| **Claude** + web search tool | Measures Claude answers with `max_uses` and user location; resumes paused turns | ✅ live |
| **Anthropic — Claude Haiku** | Structured brand extraction with a grounding check against the literal answer and an eval gate in CI | ✅ live |
| **Better Auth** | Magic-link sign-in (via Resend) and Google OAuth, organizations, JWT plugin with JWKS endpoint | ✅ live |
| **Langfuse / OpenTelemetry** | Per-scan and per-call traces with cost | ✅ live |
| **Neon Postgres + pgvector** | Primary store, queues and RAG index | ✅ live |
| **Stripe** | Catalog from `plans.json`, pricing page, billing mirror in core; checkout and portal next | 🚧 in progress |
| **Resend + React Email** | Scan-complete and weekly digest emails | 🗓 launch |

</details>

## How it is built: AI-first, spec-driven

GEOMASTER is also a portfolio piece for agentic software development. One person builds it at about 10 hours a week. AI agents write most of the code, and the owner decides what gets built and why. The process exists so that agents can work fast without drifting: every line of code traces back to a written decision, and CI decides what merges.

<img src="docs/assets/readme/delivery-flow.svg" alt="Delivery flow: PRD and ADRs decided by the owner, spec drafted by an agent, Claude Code implements one task per PR in its own worktree, four CI checks decide, green PRs auto-merge and deploy; red goes back to the agent" width="100%">

<details>
<summary><b>The flow, step by step</b></summary>

<br/>

| Step | Who | Artifact | What happens |
| --- | --- | --- | --- |
| 1. Product | Owner, with Claude in a planning chat | [`docs/PRD.md`](docs/PRD.md) | Problem, users, economics, requirements with stable IDs (`FR-SCN-05`, `NFR-02`) and phase tags (beta / launch). Product discussion happens in Spanish; repository artifacts are in English. |
| 2. Decisions | Owner, agent drafts | [`docs/adr/`](docs/adr/) | Each architectural choice is an ADR with context, options and consequences. Agents must never contradict an accepted ADR; to change course they propose a superseding one. |
| 3. Spec | Agent drafts from [`specs/_template/`](specs/_template/), owner reviews | `specs/<feature>/requirements.md`, `design.md`, `tasks.md` | Requirements in EARS form (`WHEN … THE SYSTEM SHALL …`) that trace to PRD IDs and the ADRs that constrain them. The design names classes, tables and endpoints. Tasks are sized so that one task is about one PR. |
| 4. Implementation | Claude Code, one session per task | A branch in its own git worktree | The agent reads [`CLAUDE.md`](CLAUDE.md), the PRD, the architecture and the spec, implements **only** that task with its tests, regenerates the API contract if an endpoint changed, and ticks the task in `tasks.md`. |
| 5. Pull request | Agent | PR with Conventional Commit title | The body lists what changed and `Refs: specs/<feature> T<n>, REQ-…`. Target is < 400 changed lines. |
| 6. Gate | CI | Four required checks | Unit and Testcontainers tests, typecheck and lint, contract drift, a smoke boot against an ephemeral database, and Lighthouse budgets. |
| 7. Merge and deploy | [`auto-merge.yml`](.github/workflows/auto-merge.yml) | Squash on `main` | Auto-merge is enabled on every non-draft PR; it merges as soon as the checks pass. The merge triggers the Vercel deploy and [`deploy-core.yml`](.github/workflows/deploy-core.yml). |

A real example: commit `feat(core): extraction queue and worker with grounding, cost and spans (extraction-analysis T5)` implements task T5 of [`specs/extraction-analysis/tasks.md`](specs/extraction-analysis/tasks.md), references `REQ-4, REQ-10, REQ-16, REQ-19`, adds a Flyway migration, and merged by itself when CI went green.

</details>

### Guardrails that make it safe to let agents merge

- **Written boundaries.** [`CLAUDE.md`](CLAUDE.md) lists rules agents cannot break: only core calls LLMs, only Flyway changes the schema, no hard-coded plan limits, no secrets in code, logs or prompts, every tenant query filtered by `account_id`, all UI strings in four languages.
- **Tests are part of the task.** A task is not done without its tests; Flyway migrations are tested against real Postgres with Testcontainers, and applied migrations are never edited.
- **Contract drift fails CI.** If core's OpenAPI document and the committed TypeScript types differ, the PR cannot merge.
- **Version pins for AI behaviour.** The extractor's prompt, schema, model and parameters form a fingerprint pinned by a test; changing any of them is a visible, deliberate version bump, and extractor changes must pass the eval thresholds.
- **🔑 tasks.** Tasks that need a real provider API key are marked; CI runs them against recorded fixtures, and the owner verifies them against the live API.
- **The owner keeps the brake.** Any PR can be stopped by converting it to draft or disabling auto-merge.

### What did not work

The first version of this process ([ADR-0018](docs/adr/0018-automated-pr-review-auto-approval.md)) added a Claude review agent as a required check, plus a human-approval label for schema changes. In practice it blocked routine PRs (cancelled runs, branch updates, labels that did not stick) and cost more owner time than it saved. [ADR-0019](docs/adr/0019-merge-on-green-ci.md) replaced it with "merge on green CI": test quality became the only automated gate, so the specs now require tests for every task. Keeping the superseded ADR in the repository is deliberate. It records why the decision changed.

## Roadmap

| Spec | Progress | Status |
| --- | :-: | --- |
| [Scan engine](specs/scan-engine/tasks.md) | 14 / 15 | ✅ Three engines live; live provider smoke task left |
| [Extraction & analysis](specs/extraction-analysis/tasks.md) | 10 / 11 | ✅ Live with eval gate; brands editor left |
| [GEO Score](specs/geo-score/tasks.md) | 5 / 5 | ✅ Done |
| [Dashboard](specs/dashboard/tasks.md) | 10 / 10 | ✅ Overview, Prompts, Competitors, Cited pages, Answers |
| [Recommendations](specs/recommendations/tasks.md) | 9 / 9 | ✅ Done, with lifecycle and verified impact |
| [Web design](specs/web-design/tasks.md) | 10 / 10 | ✅ Design system, light and dark |
| [Accounts & projects](specs/accounts-projects/tasks.md) | 14 / 16 | 🚧 Self-service account deletion (nDSG/GDPR) left |
| [Blog](specs/blog/tasks.md) | 7 / 8 | 🚧 12 posts × 4 languages, glossary, comparisons live |
| [Onboarding agent](specs/onboarding-agent/tasks.md) | 6 / 10 | 🚧 Prompt suggestions done; profile, competitors, guided flow next |
| [Billing](specs/billing/tasks.md) | 5 / 10 | 🚧 Catalog, pricing page, billing mirror done; checkout, webhook, portal next |
| [Artifacts (RAG)](specs/artifacts/tasks.md) | 2 / 9 | 🚧 Schema and crawler done; embeddings, retrieval, generation next |

**Milestones:** closed beta 2026-12-14 · public launch 2027-02-15 (Stripe billing, free "Does my brand appear in ChatGPT?" tool × 4 languages, email digests, full UI in EN/DE/FR/ES).

**Later (designed for, not scheduled):** Perplexity, Copilot and Google AI Overviews; "model memory" mode without search; misinformation detector; Italian; Slack and GA4 integrations; public API; Enterprise SSO.

## Running locally

Prerequisites: Node 22+, pnpm 12 (`corepack enable`), Docker (local Postgres and Testcontainers). The Gradle toolchain downloads JDK 25 if it is missing.

```bash
pnpm install
docker compose up -d db
cp .env.example .env
pnpm build      # web, shared packages and the Java core
pnpm dev        # web and core in development mode
```

Other commands: `pnpm lint` · `pnpm typecheck` · `pnpm test` · `./gradlew :core:build` · `./gradlew :core:bootRun`.

Test payments: put your Stripe **test** key (`sk_test_…`) in `.env`, then run `scripts/stripe-dev.sh` next to `pnpm dev` and pay with card `4242 4242 4242 4242`. Live keys work only in Vercel production.

LLM engines stay disabled locally until you set their key and enable flag (`OPENAI_ENABLED`, `GEMINI_ENABLED`, `CLAUDE_ENABLED`, `EXTRACTOR_ENABLED`).

## Repository map

| Path | Content |
| --- | --- |
| `apps/web` | Next.js 16 App Router, TypeScript strict, Tailwind v4, next-intl, Better Auth |
| `apps/core` | Spring Boot 4.1, Java 25, virtual threads, JDBC, Flyway, springdoc OpenAPI |
| `packages/plans` | Plan limits (JSON, read by both TypeScript and Java) |
| `packages/api-contract` | OpenAPI document and generated TypeScript types |
| `packages/i18n` | UI strings in EN, DE, FR, ES |
| `packages/ui` | Design tokens and shared components |
| `docs/` | PRD, architecture overview and report, ADRs, handoff notes |
| `specs/` | Spec Driven Development, one folder per feature |

## Author

Built by **Francisco Javier González Fernández** (Gonzalez Fernandez Snowball Effect, Switzerland): product, architecture and engineering, with Claude Code as the implementation team.
