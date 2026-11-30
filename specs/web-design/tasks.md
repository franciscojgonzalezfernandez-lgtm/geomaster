# web-design — Tasks

One task ≈ one PR (< 400 changed lines where possible).

- [x] T0 — Spec, `apps/web/PRODUCT.md`, the three direction prototypes and the owner's pick (B · Prognose).
- [ ] T1 — Tokens in `packages/ui/tokens.css`, Tailwind `@theme` mapping, `next/font` (Saira Condensed,
      Barlow, Azeret Mono), base styles (selection, focus ring, scrollbar, tabular numerals), contrast
      unit test. (REQ-1, REQ-3, REQ-5)
- [ ] T2 — Theme: no-flash head script, `ThemeToggle`, i18n strings; Playwright check. (REQ-2, REQ-18)
- [ ] T3 — App shell: `SideRail`, `TopBar`, `Segmented`, skip link; projects layout restyled; mobile tab bar. (REQ-13, REQ-14)
- [ ] T4 — Static data components: `Card`, `RangeStat`, `WhiskerRow`, `DotMatrix`, `InsufficientData`,
      `ShareBars`, `RangeBar` with unit tests on their text output. (REQ-4, REQ-6, REQ-7, REQ-8, REQ-12)
- [ ] T5 — `ScanStrip` + `ScanRadar` (client, dynamic import) on the project page for active scans. (REQ-10, REQ-15, REQ-16)
- [ ] T6 — `OutlookChart` (client canvas plume) with version markers and reduced-motion path. (REQ-9, REQ-15, REQ-16, REQ-17)
- [ ] T7 — `SearchSuggestions` container for Gemini answers. (REQ-11)
- [ ] T8 — Landing hero, sign-in, projects list, new project restyled; Lighthouse ≥ 90 mobile and desktop. (REQ-17)
- [ ] T9 — Finish review against the direction contract and `DESIGN.md` documenting the shipped system.
