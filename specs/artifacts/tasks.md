# artifacts — Tasks

🔑 = needs a live provider key or the owner's check. Beta (B) types only; launch types are added after.

- [x] T1 — Flyway `V13__rag_artifacts.sql` (`index_page`, `rag_chunk` with HNSW + GIN, `rag_embedding_call`, `artifact`); `RagProperties`, `ArtifactProperties`; core plans loader exposes `artifactsPerMonth`. (REQ-1, REQ-14, REQ-17, REQ-19; data model)
- [ ] T2 — 🔑 `EmbeddingProvider` + `OpenAiEmbeddingProvider` with cost record; retrieval eval (40 queries, EN/DE/FR/ES, recall@8) and the chosen model written into `design.md`. (REQ-4, REQ-6, REQ-8)
- [x] T3 — `SiteCrawler` (sitemap, home links, `robots.txt`, `SiteReader` guards) and pure `Chunker` with language detection; unit tests. (REQ-1, REQ-3, REQ-4)
- [x] T4 — `IndexJob` + `IndexWorker`: own site weekly (dedupe pages by final URL: `/` and `/en` can be the same page), top cited URLs after each analysed scan, hash-skip, SKIP LOCKED, plan gate, budget guard deferral; Testcontainers tests. (REQ-1, REQ-2, REQ-5, REQ-6)
- [x] T5 — `HybridRetriever` (vector + FTS, RRF, ≥ 2 own chunks, account/project/locale filter); integration tests. (REQ-7, REQ-20)
- [x] T6 — `ArtifactGenerator` + `GroundingCheck` + per-type schemas (brief, FAQ, schema) and recommendation-type mapping; scripted-adapter tests (the generator returns violations and the caller retries with them; FAQPage implies `Question`/`Answer`; no bean yet: T7 wires it with the key). (REQ-9..REQ-13)
- [ ] T7 — `ArtifactService` + `ArtifactWorker` + API (create, list, get, patch, regenerate), monthly limit, one-generating rule, budget guard; contract regenerated. (REQ-14, REQ-15, REQ-17..REQ-20)
- [ ] T8 — Web: Generate section on the recommendation detail and the artifact page (poll, view, edit, copy, regenerate, sources); i18n EN/DE/FR/ES. (REQ-15, REQ-16, REQ-21, REQ-22)
- [ ] T9 — 🔑 E2E with a scripted provider + axe; live run on rideflumserberg.ch (index, 3 artifacts per type in DE and EN), rubric scored and cost per artifact recorded here. (REQ-8, REQ-18, REQ-22)
