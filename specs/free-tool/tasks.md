# Free tool — Tasks

🔑 = needs a live key or the owner's check.

- [x] T1 — `V21__free_check.sql`, `FreeToolProperties`, `FreeCheckRepository`, `FreeChecks`: 24 h reuse, limits per client, domain and day, budget guard, cleanup. (REQ-9, REQ-10, REQ-11, REQ-16)
- [x] T2 — `FreeQuestionWriter`: brand, category and one neutral question from the home page. (REQ-5)
- [ ] T3 — `FreeCheckRunner`: site, question, engine, extraction, 90 s limit; cost in the budget guard and the backoffice. (REQ-5, REQ-8, REQ-12)
- [ ] T4 — API and `free_tool` token scope; contract regenerated. (REQ-4, REQ-6)
- [ ] T5 — Web: 12 landings, form with Turnstile, refusals, sitemap and `hreflang`; hidden until the keys exist. (REQ-1..REQ-4, REQ-10, REQ-11, REQ-13)
- [ ] T6 — Web: result page with progress, highlights, sources, suggestions, sample note and Open Graph image. (REQ-6..REQ-8, REQ-14)
- [ ] T7 — Web: send the result by email once, without storing the address. (REQ-15)
- [ ] T8 — 🔑 Owner: Turnstile keys in Vercel. Then enable in production, link from the header and the blog, check one result per engine and record its cost and time here. (REQ-8, REQ-12, REQ-13)
