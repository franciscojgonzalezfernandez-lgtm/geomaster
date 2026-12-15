# onboarding-agent — Requirements

Traces to: FR-ONB-01..05, FR-OPS-01, FR-OPS-03, NFR-01, NFR-04, NFR-05, NFR-08, NFR-12
Constrained by: ADR-0005 (Flyway owns the schema), ADR-0007 (ProviderAdapter), ADR-0010 (plan limits), ADR-0016 (API contract)
Phase: B

Today a user must type every prompt by hand (scan-engine REQ-1). A Pro user testing
rideflumserberg.ch found that slow and unclear: they do not know which questions customers ask an
AI. The onboarding agent reads the project's site, infers what the business is, and proposes a
complete prompt set per measurement language across the six intent topics. The user reviews,
edits and accepts the suggestions; hand-written prompts stay available.

The first deliverable (T1–T4) is prompt suggestions on the project page. Confirming the inferred
profile, competitor suggestions and the guided first-run flow follow (T5–T7).

## User stories

- As an SME owner, I want the platform to propose the questions my customers ask an AI so that I do not have to invent prompts myself.
- As a marketing lead, I want suggestions in every language I measure, spread across reviews, pricing, use cases, alternatives, how-to and comparison, so that the scan covers the whole buying journey.
- As a user, I want to review, edit, drop and accept suggestions (all or some) so that only prompts I agree with are measured.
- As a user, I want to keep adding my own prompts so that I can measure questions the agent missed.
- As the owner, I want every suggestion call's real cost recorded and bounded by the plan so that onboarding cannot blow the budget.

## Acceptance criteria (EARS)

### Suggestions (FR-ONB-03)
- REQ-1: WHEN a user asks for prompt suggestions for a project, THE SYSTEM SHALL return proposed prompts for each of the project's measurement languages, each with a language, one of the 6 FR-ONB-03 topics and a text written natively in that language, without storing them as prompts.
- REQ-2: THE SYSTEM SHALL size the suggestion set to the free prompt slots of the account (the plan's `prompts` limit from `plans.json` minus the account's active prompts), split evenly across the project's languages and capped per language by configuration; it SHALL never return more suggestions than fit in the plan.
- REQ-3: IF the account has no free prompt slot, THEN THE SYSTEM SHALL not call any LLM and SHALL answer 422 with `limit = prompts` and `allowed`.
- REQ-4: THE SYSTEM SHALL spread each language's suggestions across all 6 topics as evenly as the count allows.
- REQ-5: THE SYSTEM SHALL not suggest a prompt whose text (case- and whitespace-insensitive) equals an active prompt of the project or another suggestion in the same response.
- REQ-6: WHEN suggesting, THE SYSTEM SHALL ground the proposals in the project's domain, country and region and, when reachable, the visible text of the site's home page; IF the home page cannot be read, THEN THE SYSTEM SHALL still suggest from the domain and location alone and say so in the response (`siteRead = false`).
- REQ-7: THE SYSTEM SHALL return the inferred business profile used for the suggestions (brand name, category, offering, location) so the user can see what the prompts are based on (FR-ONB-01, read-only in this phase).

### Safety and cost (NFR-04, NFR-05, FR-OPS-03)
- REQ-8: THE SYSTEM SHALL call the LLM only from `apps/core` through the `ProviderAdapter` layer and SHALL record, per call, the account, project, purpose, model requested and served, input and output tokens, real cost in CHF, price version and latency.
- REQ-9: THE SYSTEM SHALL pass the home page text to the model as untrusted document content, never as instructions, and SHALL validate the model output against a strict schema (known topics, the requested language, text length 1..300); invalid items are dropped.
- REQ-10: THE SYSTEM SHALL fetch the home page only over HTTP(S) on the project's own domain, refusing hosts that resolve to loopback, private, link-local or otherwise non-public addresses, following at most 3 redirects, with a timeout and a size cap.
- REQ-11: IF the LLM call fails, is refused or returns no valid suggestion, THEN THE SYSTEM SHALL answer 503 with `reason = suggestions_unavailable` and store no prompt.
- REQ-12: THE SYSTEM SHALL return suggestions only for a project of the caller's account (404 otherwise, as accounts-projects REQ-7).

### Accepting (FR-ONB-04)
- REQ-13: WHEN a user accepts a set of prompts, THE SYSTEM SHALL create them all or none in one transaction, validating each like scan-engine REQ-1 (language of the project, known topic, text 1..2000) and checking the plan's `prompts` limit once for the whole set.
- REQ-14: WHEN an accepted text equals (case- and whitespace-insensitive) an active prompt of the project in the same language, THE SYSTEM SHALL skip it instead of creating a duplicate, and report how many were skipped.

### Web (FR-ONB-04, NFR-08)
- REQ-15: WHEN a user opens a project page, THE SYSTEM SHALL offer a "Suggest prompts" action next to the hand-written prompt form, which stays available.
- REQ-16: WHEN suggestions arrive, THE SYSTEM SHALL list them by language and topic with a checkbox (selected by default) and an editable text, plus "Accept selected", "Select all / none" and "Discard"; the user can edit text before accepting.
- REQ-17: THE SYSTEM SHALL show every string of the suggestion flow in EN, DE, FR and ES, show progress while suggesting, and translate 422 and 503 problems into localized messages.

### Prompts without asking (owner feedback 2026-12-05)
- REQ-21: WHEN a user starts a scan of a project that has no active prompt, THE SYSTEM SHALL first suggest a prompt set (REQ-1..REQ-6) and store all of it as the project's prompts (REQ-13), then plan the scan, in the same request and without any extra screen.
- REQ-22: IF suggestions are disabled, unavailable or there is no free prompt slot, THEN THE SYSTEM SHALL store nothing and refuse the scan as before (`no_prompts`, scan-engine REQ-16).
- REQ-23: WHILE the project already has at least one active prompt, THE SYSTEM SHALL scan exactly those prompts and SHALL not suggest; hand-written prompts are never replaced.

### Background prompt pack (T9, T10)
- REQ-24: WHEN a user clicks "Suggest prompts", THE SYSTEM SHALL, in the background, suggest a set for the plan's free prompt slots (REQ-1..REQ-6), store all of it (REQ-13) and start a scan of the project, without a review step.
- REQ-25: WHILE a pack is running for a project, THE SYSTEM SHALL not start another; a second click returns the running pack.
- REQ-26: THE SYSTEM SHALL keep each pack's state (running, done, failed; prompts created; scan; error) so that a user who leaves the page and returns sees its progress and outcome.
- REQ-27: IF a step fails, THE SYSTEM SHALL record why (no free slot, suggestions unavailable, the scan refusal reason, or a restart that interrupted it), SHALL still start a scan when the project has prompts, and SHALL never leave a half-stored set.

### Later (not in T1–T4)
- REQ-18: WHEN a project is created, THE SYSTEM SHALL show the inferred profile for the user to confirm or correct before suggesting (FR-ONB-01).
- REQ-19: WHEN a user asks for competitor suggestions, THE SYSTEM SHALL propose real competitors, at most as many as the plan's free `competitorsPerDomain` slots, none matching a brand already tracked, and SHALL store only those the user accepts after editing them (FR-ONB-02). IF no slot is free, THEN THE SYSTEM SHALL not call any LLM.
- REQ-20: THE SYSTEM SHALL complete the onboarding (crawl, profile, competitors, prompts) in under 3 minutes at p95 (FR-ONB-05).
- REQ-28: WHEN a user reaches the competitors step of the first run and the project tracks no competitor, THE SYSTEM SHALL detect competitors (REQ-19 proposals) and store them within the plan's free `competitorsPerDomain` slots without asking the user to type or confirm, SHALL show what it stored, and SHALL let the user remove any of them or add one by hand. IF none is found or detection is unavailable, THEN THE SYSTEM SHALL say so and offer the manual form (FR-ONB-02; owner decision 2026-12-15: REQ-19's review step stays only for "Suggest competitors" on the Competitors page).

## Out of scope

- A multi-page crawl and the RAG index of the site (artifacts and gap analysis specs).
- Persisting the reviewable suggestion list between page loads (the background pack, REQ-24..REQ-27, stores its prompts directly).
- Suggesting prompts in languages the project does not measure.
