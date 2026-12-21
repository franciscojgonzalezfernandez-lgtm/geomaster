# web-design — Tasks

One task ≈ one PR (< 400 changed lines where possible).

- [x] T0 — Spec, `apps/web/PRODUCT.md`, the three direction prototypes and the owner's pick (B · Prognose).
- [x] T1 — Tokens in `packages/ui/tokens.css`, Tailwind `@theme` mapping, `next/font` (Saira Condensed,
      Barlow, Azeret Mono), base styles (selection, focus ring, scrollbar, tabular numerals), contrast
      unit test. (REQ-1, REQ-3, REQ-5)
- [x] T2 — Theme: no-flash head script, `ThemeToggle`, i18n strings; Playwright check. (REQ-2, REQ-18)
- [x] T3 — App shell: `SideRail`, `TopBar`, `Segmented`, skip link; projects layout restyled; mobile tab bar. (REQ-13, REQ-14)
- [x] T4 — Static data components: `Card`, `RangeStat`, `WhiskerRow`, `DotMatrix`, `InsufficientData`,
      `ShareBars`, `RangeBar` with unit tests on their text output. (REQ-4, REQ-6, REQ-7, REQ-8, REQ-12)
- [x] T5 — `ScanStrip` + `ScanRadar` (client, dynamic import) on the project page for active scans. (REQ-10, REQ-15, REQ-16)
- [x] T6 — `OutlookChart` (client canvas plume) with version markers and reduced-motion path. (REQ-9, REQ-15, REQ-16, REQ-17)
- [x] T7 — `SearchSuggestions` container for Gemini answers. (REQ-11)
- [x] T8 — Landing hero, sign-in, projects list, new project restyled; Lighthouse ≥ 90 mobile and desktop. (REQ-17)
- [x] T9 — Finish review against the direction contract and `DESIGN.md` documenting the shipped system.

Landing motion (owner-approved proposal, 2026-12-14). Each PR branches from `main`.

- [x] T10 — `HideOnScroll` public header, `btn-fill` hover/focus sweep on the shared buttons, `Disclosure`
      for the pricing FAQ; Playwright checks including reduced motion. (REQ-15, REQ-16, REQ-19, REQ-20, REQ-21)
- [x] T11 — Landing sections "statement", "GEO Score with interval" (count-up on demo data), ticker of engines,
      languages and markets, and the dark "how a scan works" band. (REQ-6, REQ-15, REQ-16, REQ-17, REQ-18)
      The band grows in by scale only (REQ-15 allows no animated corner radius); the ticker has a pause checkbox (WCAG 2.2.2).
- [x] T12 — Landing "live answer" demo: an answer reveals word by word with the brand mention highlighted,
      labelled as demo data, full text in the DOM; landing FAQ with `Disclosure`. (REQ-15, REQ-16, REQ-17, REQ-18)
- [x] T13 — App header fits phones: controls in a menu below 768 px. (REQ-22)
- [x] T14 — Glanceable controls: `Select`, `LevelMeter`, `Count`, `Badge`/`Tag`/icons; recommendation card with priority stripe,
      badges, tags, meters and one-click status; filters apply on change; no native selects on project screens. (REQ-23)
- [x] T15 — The same vocabulary on Overview, Prompts, Competitors, Cited pages, Answers and Business profile; the per-engine
      dot grid becomes a one-line `HitsBar`. (REQ-8, REQ-23)
- [x] T16 — Public header, hero and footer show "My projects" when the session cookie is present (`AccountLink` in Suspense, no database read); e2e both ways. (REQ-24)
