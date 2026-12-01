# geo-score — Tasks

One task ≈ one PR, < 400 changed lines. No task needs a provider API key.

- [ ] T1 — `ScoreCalculator` + `Wilson` + cluster bootstrap + `Weights` with formula-version pin
      (pure Java, unit tests only; no schema, no endpoints). (REQ-2..REQ-6, REQ-11)
- [ ] T2 — Flyway `V9__geo_score.sql` (`score_snapshot`, `score_snapshot_engine`,
      `score_snapshot_brand`), `AnswerFactRepository` and `WindowLoader` with integration tests on
      seeded scans. (REQ-7, REQ-8, REQ-16)
- [ ] T3 — `ScoreSnapshotJob` sweep (upsert, SKIP LOCKED) and invalidation from `ReResolveJob`;
      `score.snapshot` span. (REQ-1, REQ-9, REQ-10, REQ-19)
- [ ] T4 — `GET /v1/projects/{projectId}/score` with engine/locale/topic filters (stored snapshot
      unfiltered, on-read calculation filtered), states `no_data`/`scanning`/`ready`; contract
      regenerated. (REQ-11..REQ-13, REQ-16, REQ-17)
- [ ] T5 — `GET /v1/projects/{projectId}/score/history` with version markers, `historyMonths`
      cut-off, `from`, `projection: null`; contract regenerated; p95 check on a Premium-sized
      fixture. (REQ-14, REQ-15, REQ-17, REQ-18)
