# web-audit — Tasks

- [x] T1 — `RobotsTxt.parse(text, product)` + pure `AuditChecks` (six checks, weights, score, evidence, `audit-1`) with fixture unit tests. (REQ-1, REQ-2)
- [x] T2 — Flyway `V19__web_audit.sql`; `WebAuditor` (≤ 4 guarded fetches), `AuditRepository`, `AuditWorker` (SKIP LOCKED, retries, failed keeps last score, 5-minute sweep queues stale audits); tests. (REQ-3..REQ-5, REQ-7, REQ-11)
- [x] T3 — `ScoreSnapshotJob` uses the latest done audit as T (`geo-1`), the audit is recorded in `versions`, and a project's latest no-T snapshot is recomputed once an audit exists (older snapshots keep what was known); tests. (REQ-8)
- [ ] T4 — `technical` candidates from failed/partial checks with evidence and point range; i18n templates; tests. (REQ-9)
- [ ] T5 — API `GET`/`POST /v1/projects/{id}/audit`; contract regenerated. (REQ-6, REQ-10)
- [ ] T6 — Web: Technical card on the overview with checks, evidence and re-run; EN/DE/FR/ES; axe. (REQ-10)
