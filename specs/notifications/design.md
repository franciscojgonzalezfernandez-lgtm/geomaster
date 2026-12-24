# Notifications — Design

Implements: REQ-1..REQ-13  ·  Constrained by: ADR-0004, ADR-0005, ADR-0014

## Overview

Core decides *that* someone must be told and keeps an outbox; web decides *how it reads* and sends it
with Resend (ADR-0014). Core posts the notification's id to web, web reads the row and what it needs
from Postgres, sends, and answers; core records the outcome.

```
extraction poller ──wake──▶ NotificationWorker (core)
                              enqueue due rows ─▶ notification (outbox)
                              claim (SKIP LOCKED, lease) ─▶ POST {web}/api/notifications/deliver {id}
                                                             web: load row, compose, Resend
                              sent / skipped / retry  ◀──────  204 / 410 / anything else
```

## Components and interfaces

- **`NotificationRepository` (T1)**: finds what is due with one idempotent `INSERT … SELECT … ON CONFLICT
  DO NOTHING` per kind, claims, and stores outcomes.
- **`NotificationSender` (T1)**: `Outcome send(UUID id)`; the HTTP one answers `SENT` (2xx), `GONE` (410) or `RETRY`.
- **`NotificationWorker` (T1)**: one `AdaptivePoller` on `WorkSignal.NOTIFICATION`, woken after each
  analysis sweep that did something. The time-based rules (30 minutes, 3 hours) are picked up at the
  idle ceiling at the latest, so an idle core still lets the database sleep (idle-database REQ-3).
- **`POST /api/notifications/deliver` (T2, web)**: takes `{id}`. Sends only a row whose status is
  `sending` with a live lease; anything else is 410. No shared secret: ids are random UUIDs, and the worst a
  caller holding one can do is trigger the email core is already sending, which Resend deduplicates
  (`Idempotency-Key` = notification id, kept 24 h, longer than the retry window).
- **Preferences (T3)**: `PATCH /v1/users/me/notifications` in core (web reads the row itself) and a switch in
  the account settings. `/api/notifications/unsubscribe?token=…`: `POST` turns scan emails off (RFC 8058), `GET`
  leads to `/<locale>/unsubscribe`, which asks first, because mail scanners follow links. Web finds the token's
  user and calls core as that user. The worker creates the row, and so the token, before it claims; web
  skips a notification whose user has opted out meanwhile.
- **Weekly summary (T5)**: due on Mondays from 7:00 in Zurich when an account has two or more active projects and at least one
  scored in the last 7 days. It has its own switch, and its links carry `kind=weekly`; links without a kind are
  from scan emails.

## Data model

`V20__notifications.sql`

- `notification`: account, user, project, scan, `kind` (`scan_finished`, `scan_failed`, `weekly_summary`),
  `dedupe_key`, status (`pending`, `sending`, `sent`, `skipped`, `failed`), attempts, lease, error, times.
  `UNIQUE (user_id, dedupe_key)` is what makes REQ-1 and REQ-9 hold. It stores no address and no content.
- `notification_preference`: one row per user, `scan_emails`, `weekly_summary`, `unsubscribe_token`. No row means
  both on.

Dedupe keys: `scan_finished:<scan>`, `scan_failed:<scan>` (plus the 7-day rule in the query),
`weekly_summary:<account>:<ISO week>`.

## Error handling and idempotency

- Enqueueing is repeatable: the same scan gives the same key. A repaired scan keeps its id, so it is not
  announced twice.
- The weekly scheduler starts a new scan every hour while a project's scans fail, so the failure notice is limited per
  project, not per scan.
- A crash after Resend accepted the email leaves the row `sending`; the lease expires, the retry carries the same idempotency
  key and nothing is sent twice.
- Core treats every answer other than 2xx and 410 as retryable: 1, 5, 25, 125 minutes. Pending rows older than 24 h become `failed`.

## Cost and limits

No LLM calls. Resend: about 5 emails a month per single-project customer.

## Testing strategy

- Core, on Postgres: who is told, once, after what; repaired, old, opted-out and failed scans; claims and leases; each sender outcome.
- Web: every kind in four languages (HTML and text), with and without change and score; the route's refusals.
- e2e: settings switches and one-click unsubscribe, with axe.
