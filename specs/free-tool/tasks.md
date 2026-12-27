# Free tool — Tasks

🔑 = needs a live key or the owner's check.

- [x] T1 — `V21__free_check.sql`, `FreeToolProperties`, `FreeCheckRepository`, `FreeChecks`: 24 h reuse, limits per client, domain and day, budget guard, cleanup. (REQ-9, REQ-10, REQ-11, REQ-16)
- [x] T2 — `FreeQuestionWriter`: brand, category and one neutral question from the home page. (REQ-5)
- [x] T3 — `FreeCheckRunner`: site, question, engine, extraction, 90 s limit; cost in the budget guard and the backoffice. (REQ-5, REQ-8, REQ-12)
- [x] T4 — API and `free_tool` token scope; contract regenerated. (REQ-4, REQ-6)
- [x] T5 — Web: 12 landings, form with Turnstile and a required email, notice to the operators, refusals, sitemap and `hreflang`; hidden until switched on. (REQ-1..REQ-4, REQ-10, REQ-11, REQ-13, REQ-17)
- [x] T6 — Web: result page with progress, highlights, sources, suggestions, sample note and Open Graph image. (REQ-6..REQ-8, REQ-14)
- [x] T7 — Web: send the result by email once; the free tool, the email address and Cloudflare in the privacy policy (EN, DE, FR, ES). (REQ-15, REQ-17)
- [ ] T8 — 🔑 Owner: Turnstile keys in Vercel. Then enable in production (`FREE_TOOL_ENABLED` in core, then `NEXT_PUBLIC_FREE_TOOL=true` in web and redeploy), link from the header and the blog, check one result per engine and record its cost and time here. (REQ-8, REQ-12, REQ-13)
