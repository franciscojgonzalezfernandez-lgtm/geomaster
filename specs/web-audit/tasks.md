# web-audit — Tasks

- [ ] T1 — `RobotsTxt.parse(text, product)` + pure `AuditChecks` (six checks, weights, score, evidence, `audit-1`) with fixture unit tests. (REQ-1, REQ-2)
- [ ] T2 — Flyway `V19__web_audit.sql`; `WebAuditor` (≤ 5 guarded fetches), `AuditRepository`, `AuditWorker` (SKIP LOCKED, retries, failed keeps last score); planner queues a stale audit; tests. (REQ-3..REQ-5, REQ-7, REQ-11)
- [ ] T3 — `ScoreSnapshotJob` uses the latest done audit as T (`geo-1`); tests. (REQ-8)
- [ ] T4 — `technical` candidates from failed/partial checks with evidence and point range; i18n templates; tests. (REQ-9)
- [ ] T5 — API `GET`/`POST /v1/projects/{id}/audit`; contract regenerated. (REQ-6, REQ-10)
- [ ] T6 — Web: Technical card on the overview with checks, evidence and re-run; EN/DE/FR/ES; axe. (REQ-10)
