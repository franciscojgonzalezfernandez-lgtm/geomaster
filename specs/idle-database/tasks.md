# Idle database — Tasks

- [x] T1 — Fly check on `/actuator/health/liveness` (no database), probes enabled, Hikari `minimum-idle=0`, `idle-timeout=60s`, no keepalive; test that liveness is UP without a database. (REQ-1, REQ-2)
- [ ] T2 — `com.geomaster.core.jobs`: `IdleBackoff`, `WorkSignal` (after-commit wake), `AdaptivePoller`; `geomaster.jobs.idle-ceiling=15m`; unit tests. (REQ-3, REQ-4, REQ-7)
- [ ] T3 — Scan and extraction workers on `AdaptivePoller`; `ScanPlanner` and the extraction enqueue wake them; score snapshots and recommendations keep running after each extraction drain. (REQ-3, REQ-4, REQ-6)
- [ ] T4 — Artifact, audit and index workers on `AdaptivePoller`; their enqueue points wake them; sweeps no more often than the ceiling while idle. (REQ-3, REQ-4, REQ-5, REQ-6)
- [ ] T5 — 🔑 Production check: Neon compute hours per day for a week after T4, recorded here; adjust the ceiling if needed. (REQ-6)
