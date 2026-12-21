# Idle database — Requirements

Traces to: NFR-04 (cost), NFR-02 (reliability), FR-SCN-05 · Extends: ADR-0004 (Postgres job queue), ADR-0005 (Neon)

Neon bills compute by the hour and suspends a compute only after a few minutes with no queries. Core
queried the database every few seconds even with nothing to do: each queue poller (scan units every
2 s per engine, artifacts every 5 s, index every 10 s, audits every 30 s, extraction) and the Fly
health check every 30 s (`/actuator/health` includes the database). The compute never suspended,
used about 730 hours a month, and on 2026-12-19 the Neon plan limit stopped production.

## User stories

- As the owner, I want the database to sleep when nobody is using GEOMASTER, so that the fixed costs stay within budget and the plan limit is not hit again.
- As a user, I want a scan, an artifact or an audit to start as quickly as before, so that saving cost does not make the product feel slower.

## Acceptance criteria (EARS)

- REQ-1: THE platform health check of core SHALL NOT query the database; THE SYSTEM SHALL keep a health endpoint that includes the database for the uptime and production smoke checks.
- REQ-2: WHILE the connection pool has no work, THE SYSTEM SHALL close its idle connections within 2 minutes and SHALL NOT send keepalive queries.
- REQ-3: WHEN a queue poller finds no work, THE SYSTEM SHALL lengthen its next wait, doubling from the queue's base interval up to an idle ceiling (default 15 minutes, configurable); WHEN it finds work, THE SYSTEM SHALL return to the base interval.
- REQ-4: WHEN core itself enqueues work (scan units planned, an extraction enqueued, an artifact requested, an audit requested, pages queued for indexing, a scan finished), THE SYSTEM SHALL wake the consuming poller at once, so that the work starts within its base interval whatever the backoff.
- REQ-5: WHILE no work is queued, THE SYSTEM SHALL run the periodic sweeps (stale audits, cited and own pages to index, scan repair) no more often than the idle ceiling.
- REQ-6: WHILE core is idle, THE SYSTEM SHALL leave the database without queries for at least 10 minutes at a time, except for the hourly scan scheduler and external checks.
- REQ-7: IF a wake-up is lost (another process enqueued, or core restarted), THEN THE SYSTEM SHALL still pick the work up within the idle ceiling; no work is ever dropped.

## Out of scope

- Postgres `LISTEN/NOTIFY`: a listening connection must stay open, which keeps the compute awake. Only core enqueues work, and it runs on one machine, so an in-process signal is enough.
- Changing the Neon plan or region (owner decision).
- Fly scale-to-zero of core itself.
