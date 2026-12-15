# onboarding-agent — Design

Implements: REQ-1..REQ-17 (T1–T4)  ·  Constrained by: ADR-0005, ADR-0007, ADR-0010, ADR-0016

## Overview

```
web project page ── POST /v1/projects/{id}/prompt-suggestions ──▶ core PromptSuggestionService
                                                                   1. slots = plan.prompts − active prompts (REQ-2, REQ-3)
                                                                   2. SiteReader: GET https://{domain}/ → visible text (REQ-6, REQ-10)
                                                                   3. one Claude call per language, in parallel (virtual threads)
                                                                      StructuredRequest → ProviderAdapter.extractStructured
                                                                   4. validate, dedupe, cut to quota (REQ-4, REQ-5, REQ-9)
                                                                   5. record each call in onboarding_llm_call (REQ-8)
                ◀── { profile, siteRead, suggestions[] } ─────────
user edits / unticks ─ POST /v1/projects/{id}/prompts/batch ─────▶ PromptService.createAll (REQ-13, REQ-14)
```

One call per language rather than one big call: each language is written natively, calls run in
parallel, and a Pro project with 4 languages × 25 prompts answers in about the time of one
25-prompt call (≈ 15 s) instead of one 100-prompt call. The profile (brand, category, offering,
location) is part of each call's output; the response uses the first language's profile, in that
language. A separate profile call would add a round trip for little gain at this stage; it comes
with REQ-18, when the profile is stored and confirmed.

## Components and interfaces

### Core (`com.geomaster.core.onboarding`)

| Component | Role |
| --- | --- |
| `SuggestionsProperties` | `geomaster.suggestions.*`: enabled, model (default `claude-sonnet-5-5`), effort, max tokens, timeout, `max-per-language` (generation size cap, not a plan limit), prices |
| `SiteReader` | Guarded home-page fetch → visible text, max 8 000 chars (REQ-6, REQ-10) |
| `SuggestionPrompt` | System prompt + JSON schema from `classpath:onboarding/` |
| `PromptSuggester` | One structured call for one language; strict parsing (REQ-9) |
| `PromptSuggestionService` | Plan slots, quotas per language/topic, parallel calls, dedupe, cost recording |
| `PromptSuggestionsController` | `POST /v1/projects/{projectId}/prompt-suggestions` |
| `PromptsController` (+) | `POST /v1/projects/{projectId}/prompts/batch` |

`SuggestionsConfig` wires a `ClaudeAdapter` (extraction-only constructor; the request names the
model) when `geomaster.suggestions.enabled=true`, with the shared `ANTHROPIC_API_KEY`. Without it
the endpoint answers 503 `suggestions_unavailable`. Tests plug a scripted `ProviderAdapter`.

### API

`POST /v1/projects/{projectId}/prompt-suggestions` (no body) →
```json
{ "siteRead": true,
  "profile": { "brand": "Ride Flumserberg", "category": "Snowboard school", "offering": "…", "location": "Flumserberg, CH" },
  "suggestions": [ { "locale": "de", "topic": "reviews", "text": "Wie gut ist Ride Flumserberg?" } ] }
```
Errors: 404 (project), 422 `limit=prompts` (no slot), 503 `reason=suggestions_unavailable`.

`POST /v1/projects/{projectId}/prompts/batch` `{ "prompts": [ {locale, topic, text} ] }` (1..250 items) →
`201 { "created": [PromptResponse], "skipped": n }`. 422 with `field` (+ `index`) or `limit=prompts`.

### Quotas (REQ-2, REQ-4)

`slots = plan.prompts − activeForAccount` (`null` limit = unlimited → `max-per-language × languages`).
Per language `n_l = min(max-per-language, ⌊slots / L⌋ + (l < slots mod L ? 1 : 0))`; languages with
`n_l = 0` are skipped. The model is asked for exactly `n_l` items with a per-topic quota
`⌊n_l / 6⌋ (+1 for the first n_l mod 6 topics)`; the service keeps at most the quota per topic.

### Web

`PromptSuggestions` client component in the prompts section of `projects/[id]`: a button calls the
`suggestPrompts` server action; the result renders as an editable checklist grouped by language and
topic; "Accept selected" sends the edited, ticked items to `acceptPrompts` (batch endpoint), then
`refresh()`. State lives in the component only. Pure helpers (`groupSuggestions`, `selectedPayload`,
problem mapping) live in `lib/prompt-suggestions.ts` and are unit-tested.

## Data model

Flyway `V10__onboarding_llm_call.sql` — tenant-owned cost record (REQ-8):

```sql
onboarding_llm_call(id, account_id, project_id, purpose ('prompt_suggestions'), locale,
  requested_model, model, input_tokens, output_tokens, cost_chf numeric(12,6), price_version,
  latency_ms, outcome ('ok' | 'refusal' | 'max_tokens' | 'invalid' | 'error'), created_at)
```
`FOREIGN KEY (project_id, account_id) → project`. The backoffice (FR-OPS-01) sums it with
`llm_call` and `answer_extraction` costs.

## Error handling and idempotency

- Suggesting is read-only: retrying is safe and costs one more call set.
- A language whose call fails is dropped; if every language fails or all output is invalid → 503.
- Accepting is all-or-none in one transaction under the account lock (same lock as scan-engine REQ-1);
  duplicates are skipped (REQ-14), so a double submit creates nothing twice.
- Provider error bodies are never propagated (ClaudeAdapter already strips them).

## Cost and limits

Sonnet 5.5 at $2 / $10 per M tokens: ~3k input (system + site text) and ~1.5k output for 25
prompts ≈ USD 0.021 ≈ CHF 0.017 per language; a Pro project with 4 languages ≈ CHF 0.07. No web
search. The plan's `prompts` limit bounds output; `max-per-language` bounds latency and cost for
unlimited plans.

## Testing strategy

- `SiteReaderTest`: HTML → text, private-address refusal, redirect cap (local HTTP server).
- `PromptSuggesterTest`: strict parsing, invalid items dropped, topic quotas.
- `PromptSuggestionsApiTest` (Testcontainers + scripted adapter): sizes from `plans.json`, 422 without
  slots and no LLM call, dedupe against existing prompts, cost row written, 404 across accounts, 503.
- `PromptsApiTest` (+): batch all-or-none, limit checked once, duplicates skipped.
- `OpenApiContractTest`: contract regenerated in the same PR.
- Web unit (`vitest`): grouping, payload of edited/selected items, problem mapping; `messages.test.ts`
  keeps EN/DE/FR/ES keys aligned.

## Scan without prompts (T8, REQ-21..REQ-23)

`ScanService.start` calls `PromptSuggestionService.fillIfEmpty(projectId)` before `ScanPlanner.start`.
When the project has no active prompt and a suggester is configured, it runs the same suggestion
path as the endpoint and stores every suggestion through `PromptService.createAll` (its own
transaction; the LLM calls stay outside any transaction). `SuggestionsUnavailableException` and
`PlanLimitExceededException` are logged and swallowed, so the planner refuses with `no_prompts`
exactly as before. The web "Scan now" button is unchanged; on a first scan its pending label says
prompts are being prepared, since the request can take up to a minute. The weekly scheduler does not
auto-suggest: it only picks projects that already have active prompts (`WeeklyScanScheduler`), and a
project gets them on its first manual scan.

## Business profile (T5, T11, REQ-18)

`project_profile` (V16) holds at most one profile per project; `confirmed_at IS NULL` means inferred only.

| Endpoint | Behaviour |
| --- | --- |
| `GET /v1/projects/{id}/profile` | `{ profile }`, null when none |
| `POST /v1/projects/{id}/profile/inference` | One small Claude call (`profile-v1.txt`, the `profile` object of `schema-v1.json`) in the project's first language. A stored profile is returned without a call, so reloads cost nothing. 503 `suggestions_unavailable` on failure |
| `PUT /v1/projects/{id}/profile` | Confirms or corrects; works without a prior inference. `brand` and `category` required, each field one line of at most 200 characters, else 422 with `field` |

- The call goes through `PromptSuggester` (same model, adapter and prices) and is recorded in
  `onboarding_llm_call` with purpose `profile_inference`.
- Only a **confirmed** profile reaches the suggestion instruction, as JSON marked as data. All three
  callers (endpoint, pack, scan without prompts) share `PromptSuggestionService.suggest`, so all use it.
- Confirming informs suggestions but does not gate them: REQ-21 asks for a first scan without any extra
  screen, so a user who skips the step gets suggestions from the site alone, as before.
- Web: creating a project continues to `/projects/{id}/profile`, also linked in the project rail. The page
  only reads; a server action started on arrival runs the inference, because it is billed. If it fails,
  the same form opens empty. The first confirmation continues to the project; later ones stay on the page.
- `ProfileLiveTest` makes one real call (`GEOMASTER_PROVIDER_SMOKE=true` and `ANTHROPIC_API_KEY`).
- Known limit: two simultaneous first inferences make two calls; the first one stored wins.

## Competitor suggestions (T6, REQ-19)

`POST /v1/projects/{id}/competitor-suggestions` → `{ siteRead, suggestions: [{ name, domain }] }`, closest first.

- One small Claude call (`competitors-v1.txt`, `competitors-schema-v1.json`) in the project's first language,
  from the home page, the location, the **confirmed** profile and the brands already tracked. Recorded in
  `onboarding_llm_call` with purpose `competitor_suggestions` (V17). No web search.
- The model may invent names, so it is told to return fewer rather than guess, `domain` is empty unless it is
  sure, and nothing is stored: the user reviews first. An empty list is a valid answer (200), not a failure.
- Core drops proposals whose name or domain key matches a tracked brand or an earlier proposal
  (`BrandNormalizer`), and blanks malformed domains, so each proposal can be added as it is.
- 422 `limit=competitorsPerDomain` without a free slot (no model call); 503 as for prompts.
- Web: a checklist in the brands editor, all ticked and editable. "Add selected" uses the existing
  `POST …/brands`, one per row; refused rows stay with their reason.

## Guided first run (T7, REQ-20)

A project that has never been scanned is in setup. Three steps, each a page under the project, each skippable:

| Step | Route | What happens |
| --- | --- | --- |
| 1 Profile | `/projects/{id}/profile` | As T11. Confirm or skip continues to step 2 while the project has no scan |
| 2 Competitors | `/projects/{id}/setup/competitors` | The T6 checklist, asked for once on arrival; a clean add continues to step 3. The manual form is below it, for when the model is unavailable |
| 3 First scan | `/projects/{id}/setup/scan` | What will be measured (languages, engines of the plan, competitors) and "Scan now". Starting it lands on the project, where progress shows |

- No prompt step: the first scan writes the prompts when there are none (REQ-21), so a third form would only
  add time. Prompts stay editable on the Prompts page.
- Web only: no new endpoint, migration or model call. `SetupSteps` is the shared step bar (`aria-current="step"`,
  done steps carry a check and a spoken "done").
- A profile confirmed later (project already scanned) goes back to the project, as before.
- Budget for REQ-20: profile inference, competitor proposals and prompt suggestions are one small model call
  each; the user's own reading time is the rest. The p95 can only be measured with live calls, so it is
  recorded in T4's live check, not asserted in CI.
- **T12, REQ-28 (2026-12-15):** step 2 no longer shows the review checklist. On arrival, while the project
  tracks no competitor, `detectCompetitors` asks core for proposals and adds each through `POST …/brands`;
  the page then lists what was stored, each with a remove button, and the manual form sits under "Add
  another". An invented brand is the accepted risk: it is visible at once and one click removes it. Detection
  runs again on a later arrival only while the list is still empty.
