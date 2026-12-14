# accounts-projects — Design

Implements: REQ-1..REQ-20 · Constrained by: ADR-0001, ADR-0005, ADR-0017, ADR-0010, ADR-0016

## Overview

Thin vertical slice that establishes the web↔core contract and tenant isolation.
`apps/web` owns authentication (Better Auth), session storage and the UI. `apps/core` owns the
account/project domain and is the only writer of business data it governs. Web calls core over
the typed OpenAPI client with a JWKS-signed service token; core enforces `account_id` on every query.

```
Browser → apps/web (Better Auth: magic link / Google; organization + JWT plugins)
           │  session in Postgres (Better Auth Kysely adapter, read/write; never migrates)
           │  mints short-lived EdDSA JWT {sub=userId, acct=accountId, plan} (JWT plugin)
           ▼
        apps/core REST (OpenAPI/springdoc) → Postgres (Flyway-owned, account_id everywhere)
                     ▲ verifies token against web JWKS endpoint (no shared secret)
```

## Components and interfaces

### apps/web
- Better Auth with the magic-link plugin (email via Resend, ADR-0014) and the Google social
  provider; database sessions in Postgres via Better Auth's Kysely adapter over introspected types
  (ADR-0005: web never migrates). The tenant is the business `account` that core provisions on
  `POST /v1/users/me`; the session stores it in `auth_session.active_account_id` (a Better Auth
  additional session field). The organization plugin is **not** used: it needs columns the
  `account` table does not have (slug, logo, metadata) and an invitation table, and core already
  owns account creation. Multi-user accounts (FR-ACC-03, launch) revisit this.
  Better Auth always maps an `auth_identity.password` column, so Flyway V4 adds it (unused).
- Service-token minting: Better Auth's **JWT plugin** issues a short-lived (≤ 2 min) EdDSA JWT with
  `sub`, `acct`, `plan`, `iat`, `exp`; the signing key is exposed at the app's JWKS endpoint. One
  helper wraps the generated OpenAPI fetch client and attaches `Authorization: Bearer <token>` on
  every core call. No secret is shared with core.
- Minimal UI: sign-in page (public, must keep Lighthouse ≥ 0.9), "create project" form, project
  list. All strings from `packages/i18n` in EN/DE/FR/ES (NFR-08). Interface-language switcher
  writes `app_user.interface_locale` via core.

### apps/core
- `accounts` package: `AccountService`, `ProjectService`, repositories (JDBC), REST controllers.
- `ServiceTokenFilter`: validates the bearer token (EdDSA signature against the cached web JWKS,
  `exp`), puts `accountId`/`plan` into a request-scoped `TenantContext`. Rejects invalid tokens
  with 401 (REQ-5).
- Every repository method takes `accountId` from `TenantContext`; no query runs without it (REQ-6).
  Cross-account lookups return empty → controller maps to 404 (REQ-7).
- Plan limits read from `packages/plans/plans.json` at startup into a `Plans` component (Java reads
  the JSON directly, ADR-0010); never hard-coded (REQ-11).
- Plan grants (REQ-19): `PLAN_GRANTS` env var → `geomaster.accounts.plan-grants`, a comma-separated
  list of `email=planId` (emails case-insensitive). `PlanGrants` parses it at startup and validates
  each plan id against `Plans` (unknown id fails boot). `AccountService.provisionCurrentUser()`
  (called on every web sign-in) creates the account on the granted plan, or moves an existing
  personal account to it. Emails live only in the Fly secret, never in the repo. Until billing
  exists this is the only way to change a plan; billing must treat a grant as an override.
- springdoc emits `packages/api-contract/openapi.yaml`; `openapi-typescript` regenerates web types in
  the same PR (ADR-0016); CI fails on drift.

### REST endpoints (core)
- `POST /v1/users/me` — upsert current user from token (first sign-in provisioning, REQ-2/REQ-3).
- `PATCH /v1/users/me` — set `interface_locale` (REQ-15).
- `GET /v1/account` — current account + plan.
- `GET /v1/account/export` — all of the account's data as one JSON file, owner only (REQ-20).
- `DELETE /v1/account` — delete the account and its user, owner only; 409 while a subscription would renew (REQ-18).
- `POST /v1/projects` — create project (idempotent on domain, REQ-8..REQ-13).
- `GET /v1/projects` / `GET /v1/projects/{id}` — list / fetch (account-scoped, REQ-6/REQ-7).

## Data model

Flyway `V2__accounts_projects.sql` (ADR-0005). Business tables below; **Better Auth tables are also
created by Flyway** with table names pinned in Better Auth config to avoid colliding with the
business `account` table (Better Auth's own "account" means an OAuth provider link, not a tenant).
Web's Better Auth Kysely adapter maps to these names and reads/writes them but never migrates.

Business tables:
- `account` (tenant): `id uuid pk`, `name`, `plan_id text` (matches `plans.json` id), `created_at`.
- `app_user`: `id uuid pk`, `email citext unique`, `name`, `image`, `interface_locale`
  (`en|de|fr|es`, default `en`), `created_at`.
- `account_member`: `account_id fk`, `user_id fk`, `role` (`owner|member`), pk `(account_id,user_id)`.
- `project`: `id uuid pk`, `account_id fk`, `domain text`, `country char(2)`, `region text null`,
  `status`, `created_at`; unique `(account_id, domain)` (REQ-10).
- `project_language`: `project_id fk`, `locale` (`en|de|fr|es`), pk `(project_id, locale)` (REQ-8).

Better Auth tables (created by Flyway, owned-at-rest by web via its Kysely adapter): `auth_session`,
`auth_identity` (OAuth provider links = Better Auth "account"), `auth_verification`. `app_user` is
the Better Auth user table. The organization plugin reuses business `account` / `account_member`.

Every tenant-owned table carries `account_id` (ADR-0005). Indexes on `project(account_id)`.

### Export and deletion (REQ-18, REQ-20)
- `AccountExport` holds one SQL statement per section. Postgres turns each row into JSON and core
  writes it with a cursor to a temporary file inside one read-only, repeatable-read transaction. The
  file is sent only when complete, so a slow download holds no database connection and an error is a
  clean 500 instead of a cut-off file. The file is deleted after sending.
- Web streams it from `GET /[locale]/settings/account/export` as an attachment.
- Deletion is one transaction: `account` (tables cascade on `account_id`), pending magic links for the
  email, then `app_user` (sessions and identities cascade) when no other membership is left.
- What stays: cached AI answers in `llm_call`, which hold no account reference, and invoices in Stripe
  (10 years, Swiss law). Database backups expire within the 30 days stated in the privacy policy.

## Error handling and idempotency
- Token invalid/expired/missing → 401, no DB access (REQ-5).
- Cross-account resource → 404, not 403 (REQ-7).
- Invalid domain → 422 (REQ-9); duplicate domain in same account → 200 with existing project (REQ-10).
- Plan-limit breach (domains/languages, later seats) → 422 naming the limit (REQ-12..REQ-14).
- Project create is idempotent on `(account_id, normalised domain)`; safe to retry.

## Cost and limits
- No LLM calls in this spec → no per-response cost (that starts in `scan-engine`).
- Only limits enforced here: `domains`, `languages` (from `plans.json`); `seats` is L.
- Service tokens are short-lived (≤ 2 min) to bound replay risk (NFR-05).

## Testing strategy
- Core (JUnit + Testcontainers `pgvector/pgvector:pg17`): first-sign-in provisioning (one account),
  returning user reuse, tenant isolation (account A cannot read account B → 404), domain
  normalisation + idempotent create, plan-limit rejections, invalid-token 401.
- Contract: CI regenerates `openapi.yaml` and fails on drift (ADR-0016).
- Web (Vitest): plan-limit helper reads `plans.json`, no hard-coded numbers; token minting shape.
- Web (Playwright): sign-in (magic-link dev transport) → create project → see it listed.
- Lighthouse CI on `/[locale]/signin` ≥ 0.9 in all four categories (NFR-09, ADR-0013).
- i18n: assert sign-in and create-project strings exist in EN/DE/FR/ES (NFR-08).
