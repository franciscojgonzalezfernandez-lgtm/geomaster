# accounts-projects — Tasks

One task ≈ one PR, < 400 changed lines where possible; each PR references its REQ/FR/ADR IDs.
Ordered so the slice is demonstrable end-to-end as early as possible.

- [x] T1 — Flyway `V2__accounts_projects.sql`: `account`, `app_user`, `account_member`, `project`,
      `project_language` + `auth_*` tables; `citext`, indexes, `(account_id, domain)` unique.
      (REQ-2, REQ-8, REQ-10, REQ-17; ADR-0005)
- [x] T2 — Core domain + repositories with `TenantContext`; every query scoped by `account_id`.
      (REQ-6, REQ-7; ADR-0003, ADR-0005)
- [x] T3 — `ServiceTokenFilter`: verify EdDSA JWT against cached web JWKS, populate `TenantContext`,
      401 on failure. (REQ-4, REQ-5; ADR-0017)
- [x] T4 — `Plans` component in core reading `packages/plans/plans.json`; no hard-coded limits.
      (REQ-11; ADR-0010)
- [x] T5 — Core REST: `POST/PATCH /v1/users/me`, `GET /v1/account`, `POST/GET /v1/projects`
      with domain normalisation, idempotent create, plan-limit checks. (REQ-2, REQ-3, REQ-8..REQ-13, REQ-15)
- [x] T6 — springdoc OpenAPI → `packages/api-contract/openapi.yaml`; `openapi-typescript` types;
      CI drift check. (ADR-0016)
- [x] T7 — Core tests (JUnit + Testcontainers): provisioning, returning-user reuse, tenant
      isolation 404, idempotent create, plan-limit 422, invalid-token 401. (REQ-2..REQ-13)
      Covered by `AccountsApiTest` (provisioning and reuse, 404 across accounts, idempotent create,
      422 on `domains`/`languages` limits read from `plans.json`) and `ServiceTokenFilterTest`
      (missing or invalid token 401, handler never runs).
- [x] T8 — Web: Better Auth (magic-link plugin via Resend + Google social + organization plugin),
      Postgres session via the Kysely adapter over `app_user`/`auth_*`; first-sign-in calls
      `POST /v1/users/me`. (REQ-1, REQ-2, REQ-3; ADR-0017, ADR-0014)
      Done without the organization plugin (see design); provisioning call moves to T9 with the token.
- [x] T9 — Web: enable Better Auth JWT plugin (EdDSA + JWKS endpoint); service-token helper wrapping
      the typed core client. (REQ-4; ADR-0017)
- [x] T10 — Web UI: sign-in page, create-project form, project list; interface-language switcher
      persisting `interface_locale`; all strings in `packages/i18n` EN/DE/FR/ES. (REQ-15, REQ-16; NFR-08)
- [x] T11 — Web tests: Vitest (plan-limit helper, token shape), Playwright (sign-in → create →
      list), Lighthouse CI ≥ 0.9 on `/[locale]/signin`. (NFR-09; ADR-0013)
- [x] T12 — Account settings page: download all data (`GET /v1/account/export`) and delete the account
      and its user. (REQ-18, REQ-20; NFR-06)
- [x] T13 — Core smoke job: boot core against ephemeral pgvector Postgres, assert `/actuator/health`
      UP (actuator already in `build.gradle.kts`). Done in `.github/workflows/ci-smoke.yml`. (ADR-0013)
- [x] T14 — Web smoke currently asserts `/` 200 (`ci-smoke.yml`); switch target to `/[locale]/signin`
      once the sign-in route lands. (ADR-0013 smoke gate)
- [x] T15 — Contract-drift CI: gradle task exports springdoc OpenAPI, CI regenerates and
      `git diff --exit-code` against `packages/api-contract/openapi.yaml`. (ADR-0016)
- [x] T16 — Plan grants: `PLAN_GRANTS` (`email=planId,…`) applied at provisioning and every
      sign-in; unknown plan id fails boot; no downgrade on removal. (REQ-19, REQ-11; ADR-0010)
- [x] T17 — Lighthouse gate without runner noise: each page passes on its best of 3 runs (threshold
      stays 0.9), failed runs upload their reports, and fonts preload only the "latin" files. (NFR-09; ADR-0013)
- [x] T18 — Production smoke (`.github/workflows/prod-smoke.yml`, `apps/web/test/prod`): after Vercel
      and core deploys and every 3 h; bound `flyctl` in `scripts/ensure-core-running.sh` so the uptime
      job fails instead of timing out as "cancelled". (REQ-21, NFR-03)
- [x] T19 — Sign-in page reads the Google keys at request time (behind `connection()`), not while prerendering: on Vercel
      they exist only at runtime, so the HTML lacked the button the client rendered (React #418 on every visit).
      CI starts web with dummy Google keys at runtime only; e2e asserts a clean hydration in all four locales. (REQ-1, NFR-03)
- [x] T20 — Sign-in page renders the email form once, outside Suspense; only the Google option streams in. T19 put the
      whole form behind a fallback copy of itself, so during the stream the page held two forms: typing in the first was
      lost, and the production smoke failed on two submit buttons. e2e asserts one email field before and after the stream. (REQ-1, REQ-21)
- [x] T21 — Core accepts a signing key created just after it fetched the JWKS. Two simultaneous first sign-ins make web
      create two keys; core had fetched one and refused tokens signed with the other for 30 s, which failed web-smoke.
      Fetches now have a small burst, still rate-limited. (REQ-4, REQ-5)
- [x] T22 — Email to `OPS_EMAILS` for every new sign-up, also when the address is never confirmed. (REQ-22)
