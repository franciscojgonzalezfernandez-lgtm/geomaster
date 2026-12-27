# Handoff from the claude.ai planning chat (2026-10-08)

Context that is not fully captured in the PRD or the ADRs. Read after `docs/PRD.md` and `docs/architecture.md`.

## Product decisions and their reasons

- Product name GEOMASTER, domain geo-masterizer.com (geopro.ch was taken).
- Functional reference: GenScore (genscore.es). GEOMASTER replicates its loop (measure → recommend → generate artifacts → verify) and improves it with: EN/DE/FR/ES and country/region per project, confidence intervals on every metric, verified impact of recommendations, controlled unit cost.
- GenScore observations used as benchmark: GEO Score with 5 axes (presence, prominence, share of voice, authority, technical); prompts grouped in 6 intent topics; recommendations with priority, impact/effort/confidence, literal evidence, affected prompts, "+X pt"; artifacts (comparison, content brief, lead paragraph, FAQ, schema) only in Pro; one free scan; free anonymous ChatGPT check; blog with 5 clusters. Its pricing page and free-tool page contradict each other on engines in the Free plan: GEOMASTER keeps one source of truth (`packages/plans/plans.json`).
- Artifacts were first removed and then restored by the owner: keep them, generated with RAG, and keep recommendation quality high.
- ICP: Swiss/DACH SMEs and large enterprises. Enterprise plan is custom, post-launch (SSO, roles, audit log, invoicing, DPA, SLA; indicative minimum CHF 1,500/month).
- Premium includes 90 min/month of consulting with the owner, valued at CHF 100/h.
- Dogfooding only with rideflumserberg.ch (owner's snowboard school). GenScore baseline: 20 % mention rate, scan of 2026-09-20.

## Economics (validate in beta)

- Cost assumption: CHF 0.05 per response (prompt × engine × language × run, with web search), CHF 0.25 per scan for recommendations, CHF 0.10 per artifact.
- Web search pricing seen on 2026-10-08: OpenAI $10 / 1k calls; Claude $10 / 1k searches; Gemini 3 grounding $14 / 1k queries after 5,000 free per month.
- Hard rule: monthly loss never above CHF 400. Fixed costs ~CHF 100 (PR review agents dropped, ADR-0019) (Vercel already paid ~USD 21/month). Break-even ≈ 5 paying customers.
- Daily scanning is deliberately an add-on, not a plan feature (cost).

## Working preferences of the owner

- Spec Driven Development; uses Kiro and Claude Code; PRs merge automatically when CI tests pass; no agent review gate (ADR-0019, 2026-11-19).
- ~10 h/week. Closed beta 2026-12-14, public launch 2027-02-15.
- Wants Java in the portfolio: domain lives in `apps/core` (Spring Boot), UI in `apps/web` (Next.js).
- Product conversation in Spanish; repository artifacts in English.

## Production (live since 2026-11-24)

| Piece | Where | Deploys |
| --- | --- | --- |
| Web | Vercel project `geomaster` (personal scope, not "Javi's team"), https://geo-masterizer.com (canonical; `www` 308 → apex; geomaster-coral.vercel.app still serves), functions in `fra1` | Vercel GitHub integration on push to `main`; previews per PR |
| Core | Fly.io app `geomaster-core` (fra, shared-cpu-1x 1 GB, always on, ~USD 6/month), https://geomaster-core.fly.dev | `.github/workflows/deploy-core.yml` (`FLY_API_TOKEN` repo secret); manual: `gh workflow run deploy-core.yml` |
| Database | Neon Postgres (EU). Web uses the pooled URL; core uses the direct JDBC URL. Flyway migrates on core boot | — |

- Fly org `personal` was still on the free trial with no card on 2026-11-29: Fly stops trial machines 5 minutes after each start, so core was down most of the time. Fix: add a card in Fly billing. `scripts/ensure-core-running.sh` runs after every deploy and every 3 hours (`core-uptime.yml`); it restarts a stopped core and fails the run so GitHub emails the owner.
- `prod-smoke.yml` checks production after each Vercel production deploy, after Deploy core and every 3 hours: auth API (needs the database), core health, and `/<locale>/signin` in a real browser. A red run means production is broken: GitHub emails the owner.
- While on the trial, web waits for a stopped core instead of failing: `apps/web/src/lib/core-fetch.ts` retries 502/503 and connection errors for up to 45 s (core boots in about 30 s), so the first page or action after a stop is slow, not broken.
- Neon hit its plan limit on 2026-12-19 (compute never suspended: core queried the database every few seconds) and production went down. `specs/idle-database` lets it sleep: Fly checks `/actuator/health/liveness` (no database), the pool keeps no idle connections, and queue pollers back off while idle.
- Secrets live only in Vercel env (production) and `fly secrets`; names are listed in `apps/core/fly.toml`. Never in the repo.
- Google OAuth client (project `geomaster-515216`) has redirect URIs for localhost:3000, geo-masterizer.com and geomaster-coral.vercel.app.
- Domain geo-masterizer.com bought through Vercel (2026-11-30); DNS on Vercel nameservers, managed with `vercel dns`. Production env: `BETTER_AUTH_URL` = `SITE_URL` = https://geo-masterizer.com, `EMAIL_FROM` = `GEOMASTER <hello@geo-masterizer.com>`. Core: `WEB_JWKS_URI` = https://geo-masterizer.com/api/auth/jwks, `SERVICE_TOKEN_ISSUER` = `SERVICE_TOKEN_AUDIENCE` = https://geo-masterizer.com.
- Resend: geo-masterizer.com verified in eu-west-1 for sending and receiving (DKIM, `send`/`rsend` CNAMEs, DMARC `p=none`, apex MX). Inbound mail lands in the Resend inbox `javi@geo-masterizer.com`; Resend has no forwarding to Gmail. The owner sends as `javi@geo-masterizer.com` from Gmail through Resend SMTP (`smtp.resend.com`, user `resend`), reply-to set to the owner's Gmail.
- Traces go to Langfuse EU (project in the owner's Langfuse org; AI features off). Spans: `scan.plan`, `scan.unit`, `chat <model>`, `scan.finalize`; session = scan id; no prompt/answer text unless `geomaster.telemetry.capture-content=true`. Key rotation: `scripts/set-langfuse-secret.sh`, then redeploy.
- Core runs all three engines in production: `OPENAI_ENABLED`, `GEMINI_ENABLED` and `CLAUDE_ENABLED` are `true` (Fly secrets). Gemini (scan-engine T8, `gemini-3.8-flash`) runs on the prepaid balance of the Gemini API project; Google Cloud gift credits do not apply to it. `GeminiSmokeTest` passed live on 2026-11-29 (~CHF 0.027 per answer, citations resolved to source URLs). Claude (T9, model `claude-sonnet-5-5`) reuses `ANTHROPIC_API_KEY`. A `402 RESOURCE_EXHAUSTED` from Gemini means the prepaid credits ran out: top up in AI Studio billing.
- Budget guard (budget-guard-backoffice T1) is on by default in core: forecast month loss = CHF 100 fixed + month-to-date provider spend extrapolated to month end − paid revenue × 0.6. Above CHF 400, `free` accounts stop scanning (reason `free_scans_paused`); paid, `beta` and `enterprise` never stop. Level changes are logged at WARN (`budget guard level`). Overrides: `BUDGET_ENABLED`, `BUDGET_MONTHLY_LOSS_LIMIT_CHF`, `BUDGET_FIXED_COSTS_CHF` (Fly secrets).
- Costs backoffice (budget-guard-backoffice T2–T3): `/<locale>/ops/costs` shows the month's spend by provider, purpose, account and project, cost per answer against CHF 0.05 and the guard forecast. Only emails in the web env var `OPS_EMAILS` (comma-separated; set it in Vercel production to the owner's sign-in email) see it; web then adds the `ops` scope to the service token and core serves `GET /v1/ops/costs`. Everyone else gets the not-found page.
- Sign-up alerts (accounts-projects T22): web emails `OPS_EMAILS` when someone new asks for a sign-in link or creates an account. Without `OPS_EMAILS` nobody is told, and web logs a warning.
- Scan emails (specs/notifications): core queues them and web sends them with Resend. On in production through `NOTIFICATIONS_ENABLED` and `WEB_URL` in `apps/core/fly.toml`; set `NOTIFICATIONS_ENABLED` to `false` and redeploy core to stop them. The `notification` table shows what was sent, skipped or failed.
- Auto-merge (ADR-0019) enables merges with `AUTO_MERGE_TOKEN` (fine-grained PAT, this repo only, Contents + Pull requests read/write, expires 2027-11-24), so merges trigger `push` workflows on `main` (deploy-core, CI). Renew the token before it expires; without it, merges fall back to `GITHUB_TOKEN` and `gh workflow run deploy-core.yml` is needed by hand.

## Open items

- [x] Resend: geo-masterizer.com verified (2026-11-30).
- [x] Custom domain geo-masterizer.com on Vercel; auth URLs and core token settings switched (2026-11-30).
- [ ] Vercel preview env vars (previews currently have no DB/auth config).

- [ ] Export the living PRD to `docs/PRD.md` (link inside that file).
- [ ] Brand and design phase (2026-10-19 → 2026-11-01): tokens feed `packages/ui`.
- [ ] Queue spike: own SKIP LOCKED queue vs JobRunr fallback (ADR-0004).
- [ ] Legal: VAT/EU OSS with an advisor; trademark check for GEOMASTER (Swissreg, EUIPO); confirm geo-masterizer.com registration.
- [ ] Choose the 8 SMEs invited to the beta.
