# Idle database — Design

Implements: REQ-1..REQ-7  ·  Constrained by: ADR-0004, ADR-0005, ADR-0006

## Overview

Two sources kept the Neon compute awake: platform checks and connection housekeeping (REQ-1, REQ-2),
and queue pollers on short fixed delays (REQ-3..REQ-7). The first is configuration. The second
replaces each fixed-delay loop with an adaptive loop that backs off while idle and is woken
in-process when core enqueues work.

## Components and interfaces

- **Health (T1).** Enable Spring Boot probes (`management.endpoint.health.probes.enabled=true`).
  `/actuator/health/liveness` has no database contributor; the Fly check in `apps/core/fly.toml`
  moves to it. `/actuator/health` (with the database) stays for `scripts/ensure-core-running.sh`
  and `prod-smoke.yml`, which run every 3 hours.
- **Pool (T1).** Hikari `minimum-idle=0`, `idle-timeout=60s`, `keepalive-time=0`. The first query
  after idle opens a connection (tens of ms, plus Neon's wake-up of about 1 s).
- **`IdleBackoff` (T2)**, `com.geomaster.core.jobs`: pure, `next(boolean foundWork) → Duration`.
  Base → doubled after each empty drain → capped at the ceiling; reset to base on work.
- **`WorkSignal` (T2)**: named in-process wake-ups (`scan`, `extraction`, `artifact`, `audit`,
  `index`). `wake(name)` is cheap and safe to call inside a transaction; it fires after commit
  (`TransactionSynchronization.afterCommit`) so a woken poller can see the row.
- **`AdaptivePoller` (T2)**: one virtual-thread loop per poller: run the drain, ask `IdleBackoff`
  for the wait, then wait on the signal or the timeout, whichever comes first. Replaces
  `scheduleWithFixedDelay` in the workers. `stop()` interrupts the wait.
- **Wiring (T3, T4).** Enqueue points call `signal.wake(...)`: `ScanPlanner` (scan), `ScanQueueRepository`
  / `ExtractionEnqueuer` (extraction), artifact request (artifact), audit request (audit),
  `IndexRepository.enqueue` (index). Sweeps run on the poller's own loop when it is busy, else at
  the ceiling.
- **Properties.** `geomaster.jobs.idle-ceiling=15m` (one value for all pollers); base intervals stay
  in each worker's properties.

## Data model

No change.

## Error handling and idempotency

Claims stay `FOR UPDATE SKIP LOCKED` with leases (ADR-0004). A wake-up only shortens a wait: losing one
delays work by at most the ceiling (REQ-7), never drops it. A failing drain counts as "work found"
so errors retry at the base interval, as today.

## Cost and limits

Idle core: one hourly scan-scheduler tick plus a sweep every 15 minutes at most, and external checks
every 3 hours. With Neon's suspend-after-inactivity, the compute should drop from ~730 h/month to
roughly the active hours plus a few minutes per wake-up. T5 measures it in production.

## Testing strategy

- `IdleBackoff`: unit tests (doubling, cap, reset).
- `WorkSignal` / `AdaptivePoller`: a woken loop drains at once; a wake inside a rolled-back
  transaction does not fire; stop interrupts the wait.
- Each worker: existing tests keep calling `drainOnce` directly; one test per worker that an enqueue
  wakes it.
- Health: a test that `/actuator/health/liveness` answers UP with the database down.
