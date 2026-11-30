---
version: 1
slug: "src-app-locale-projects-id-page-tsx"
primary_target: "src/app/[locale]/projects/[id]/page.tsx"
related_targets: ["src/app/[locale]/page.tsx"]
---

Scope: signed-in app (project Overview and scan results) plus public landing hero. Mode: operate for the app, persuade for the landing.
Audience: Swiss/DACH SME owners (non-expert) and marketing leads reading weekly results.
Task: know in seconds whether the AIs name the brand, how sure the number is, and what to do next.
Constraints: Lighthouse >= 90 public pages, WCAG 2.1 AA, reduced motion, EN/DE/FR/ES, Google Search Suggestions on grounded Gemini answers.
Reference prototype: docs/design/directions/b-prognose.html (owner picked 2026-11-30).

## Direction contract

THESIS: AI answers behave like weather; GEOMASTER is the forecast room. Every number is an estimate with a range, and every answer is a countable dot. Refuses the category default of a hero KPI tile row over a grey card grid.

OWN-WORLD: deep slate-teal ground (#06131A) with chart-paper light mode (#EEF4F6); one data colour for "you" (cyan #5CD6FF / #0A6E99), amber, orchid and mint for rivals; condensed display numerals (Saira Condensed), Barlow text, Azeret Mono data. Hairline grids, whiskers, shaded plumes, 6-10px radii, side rail.

STORY: the visitor sees the score and its 95% range, sees each engine's answers as dots, reads the outlook plume and the projection if actions land, then opens the top action.

FIRST VIEWPORT: side rail (project, Overview, Prompts, Competitors, Cited pages, Recommendations, Settings); top bar with title and filters (engine segmented control, language, topic, period selects); live scan strip with mini radar when a scan runs; full-width outlook card: 104px score numeral with CI strip and facts left, ensemble plume chart right.

FORM: forecast room (MeteoSwiss ensemble outlook), position 3 on the grounded list, owner-picked over the assigned roll; seed key 3689228d.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
