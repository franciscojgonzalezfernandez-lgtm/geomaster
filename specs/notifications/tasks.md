# Notifications — Tasks

- [x] T1 — Spec; `V20__notifications.sql`; core outbox: due scans and failures, claim, delivery with retries, worker on
      `AdaptivePoller`. Off unless `NOTIFICATIONS_ENABLED=true`. (REQ-1, REQ-4, REQ-9..REQ-13)
- [x] T2 — Web: `POST /api/notifications/deliver`, scan-finished and scan-failed emails in EN/DE/FR/ES, Resend with an idempotency key. (REQ-2, REQ-3, REQ-6, REQ-9, REQ-12)
- [x] T3 — Preferences: core endpoint and contract, switch in the account settings, one-click unsubscribe with
      `List-Unsubscribe` headers; preferences in the account export. (REQ-7, REQ-8)
- [ ] T4 — Turn on in production (`NOTIFICATIONS_ENABLED`, `WEB_URL` in `fly.toml`) once T2 and T3 are live; check one real email. (REQ-1, REQ-13)
- [x] T5 — Weekly summary for accounts with two or more projects, with its own switch and unsubscribe link. (REQ-5..REQ-8)
