# onboarding-agent — Tasks

One task ≈ one PR (< 400 changed lines where possible). 🔑 = needs `ANTHROPIC_API_KEY` to verify live.

- [x] T1 — Core suggestions: `V10__onboarding_llm_call.sql`, `SiteReader`, `PromptSuggester` (prompt +
      schema), `PromptSuggestionService`, `POST /v1/projects/{projectId}/prompt-suggestions`, config
      (disabled by default), contract regenerated. (REQ-1..REQ-12)
- [x] T2 — Core batch accept: `POST /v1/projects/{projectId}/prompts/batch`, all-or-none, duplicates
      skipped, contract regenerated. (REQ-13, REQ-14)
      T1 and T2 ship in one PR: both regenerate `packages/api-contract`, and PRs are never stacked.
- [x] T3 — Web: "Suggest prompts" on the project page, editable checklist, accept selected / all,
      localized errors, EN/DE/FR/ES strings. (REQ-15..REQ-17)
- [ ] T4 — 🔑 Enable in production (on by default when `ANTHROPIC_API_KEY` is set; `SUGGESTIONS_ENABLED=true` set 2026-12-05), live check on rideflumserberg.ch,
      record real cost per language in this file. (REQ-8)
- [x] T8 — Scan without prompts: "Scan now" on a project with no prompts suggests and stores the set in
      core, then starts the scan; first-scan button copy says it is preparing prompts. (REQ-21..REQ-23)
- [x] T9 — Core prompt pack: `V12__prompt_pack_run.sql`, `PromptPackService` (virtual thread; suggest → store →
      scan; boot recovery), `POST|GET /v1/projects/{projectId}/prompt-pack`, contract regenerated. (REQ-24..REQ-27)
- [x] T10 — Web: "Suggest prompts" starts the pack; a status banner on the project and Prompts pages polls while
      it runs and survives navigation; localized outcomes in EN/DE/FR/ES. (REQ-24, REQ-26, REQ-27)
- [x] T5 — Core profile: `V16__project_profile.sql`, inference call, `GET|PUT /v1/projects/{projectId}/profile`,
      `POST …/profile/inference`, suggestions based on the confirmed profile, contract regenerated. (REQ-18)
- [x] T11 — Web: profile step after project creation (confirm, correct or skip) and a way to edit it later,
      EN/DE/FR/ES strings. Needs T5. (REQ-18)
- [x] T6 — Competitor suggestions within `competitorsPerDomain`: `V17__competitor_suggestions.sql`,
      `POST /v1/projects/{projectId}/competitor-suggestions`, contract regenerated; editable checklist in the
      brands editor, EN/DE/FR/ES strings. Live quality check in T4. (REQ-19)
- [x] T7 — Guided first-run flow: step bar on the profile step, `/projects/{id}/setup/competitors` (proposals asked
      for on arrival) and `/projects/{id}/setup/scan` (first scan, which writes the prompts); every step can be
      skipped; EN/DE/FR/ES. Web only. The 3-minute p95 is measured in the live check of T4. (REQ-20)
- [x] T12 — First run detects competitors: step 2 stores the proposals on arrival (`detectCompetitors`), lists them with
      a remove button and folds the manual form under "Add another"; falls back to the form when nothing is found.
      Web only. (REQ-28)
