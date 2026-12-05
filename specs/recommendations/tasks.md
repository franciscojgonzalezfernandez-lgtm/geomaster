# recommendations — Tasks

One task ≈ one PR, < 400 changed lines. Core tasks in order; web tasks after the endpoint they read.

- [x] T1 — `plans.json`: `recommendationsVisible`, `recommendationVerification` (+ TS helpers, Java loader); Flyway `V11__recommendations.sql`. (REQ-17, REQ-18; data model)
- [x] T2 — Core `CandidateDetector`, `PointRange`, `Ranker` (pure, unit-tested per rule). (REQ-1..REQ-5)
- [x] T3 — Core `RecommendationRepository` + `RecommendationJob` with template text, key merge, dismissed keys, run idempotency; hooked after `ScoreSnapshotJob`. (REQ-8, REQ-11, REQ-12, REQ-16, REQ-24)
- [x] T4 — Core `RecommendationWriter`: agent call, schema, quote check, cost record; budget-guard skip. (REQ-6, REQ-7, REQ-10, REQ-25)
- [x] T5 — Core API: list, detail, status PATCH with transitions and plan cap; contract regenerated; schema-name uniqueness test. (REQ-17, REQ-20, REQ-21)
- [x] T6 — Core `Verifier` + baseline on `done` + decision in the job; history `projection` from open recommendations. (REQ-13..REQ-15, REQ-19)
- [x] T7 — Web Recommendations list and detail views in the rail, status control, verification rows. (REQ-20..REQ-23)
- [ ] T8 — Web Overview "Opportunities" card; e2e with a seeded recommendation + axe. (REQ-22, REQ-23)
- [ ] T9 — Core `TranslationService` (lazy per-locale text, cached). (REQ-9, REQ-10)
