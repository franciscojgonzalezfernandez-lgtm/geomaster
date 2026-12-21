# web-design — Requirements

Traces to: PRD "Fase de diseño de marca", FR-DSH-01..05, FR-SCN-07, NFR-07, NFR-08, NFR-09
Constrained by: ADR-0002, ADR-0003 (web owns rendering and i18n), ADR-0013 (Lighthouse in CI)
Phase: B

GEOMASTER's web app has no visual identity yet: plain neutral Tailwind defaults. This spec sets the
design system and applies it to the web app. The owner picked direction **B · Prognose** on
2026-11-30 from three prototypes (`docs/design/directions/`): AI answers behave like weather, so
GEOMASTER reads like a forecast room. Every number is an estimate with its range, and every
answer is a dot you can count.

## User stories

- As an SME owner, I want to see at a glance whether the AIs name my business and how sure that number is, so that I trust it without reading a methods page.
- As a marketing lead, I want results per engine and per language on one screen, so that I can report progress quickly.
- As a visitor, I want the landing page to show what GEOMASTER measures in a few seconds, so that I try the free check.
- As a user with motion sensitivity or a slow phone, I want the same information without heavy animation.

## Acceptance criteria (EARS)

### Design tokens and foundations
- REQ-1: THE SYSTEM SHALL define every colour, font, radius, spacing step and motion duration of the web app as design tokens in `packages/ui`, consumed by `apps/web` through Tailwind v4 `@theme`; components SHALL NOT use raw colour literals.
- REQ-2: THE SYSTEM SHALL provide a dark theme (slate-teal ground) and a light theme (chart-paper ground). WHEN the user has made no choice, THE SYSTEM SHALL follow `prefers-color-scheme`; WHEN the user picks a theme, THE SYSTEM SHALL keep it across visits without a flash of the wrong theme.
- REQ-3: THE SYSTEM SHALL give the semantic colours good, warning and bad, the "you" data colour and every rival series colour a contrast of at least 4.5:1 for text and 3:1 for marks against their background in both themes (WCAG 2.1 AA).
- REQ-4: THE SYSTEM SHALL never use colour as the only carrier of meaning: states, deltas and "you" also carry text, a shape or a label.
- REQ-5: THE SYSTEM SHALL use self-hosted fonts through `next/font` (display Saira Condensed, text Barlow, data Azeret Mono) with full Latin coverage for DE and FR, and tabular numerals wherever digits line up.

### Data display
- REQ-6: WHEN the UI shows a proportion or score with an interval, THE SYSTEM SHALL draw the estimate and its 95% interval on the same scale and print both as text (for example "20% · 16–25").
- REQ-7: IF a breakdown has fewer than 30 answers, THEN THE SYSTEM SHALL show "Not enough data" with the current count and the threshold instead of a number (PRD measurement rules).
- REQ-8: WHEN the UI shows mention results for an engine, THE SYSTEM SHALL be able to show them on one line per engine: the count written out ("25 of 96") and one bar filled to that share. (Changed 2026-12-15: the dot per answer took a screen of scroll at 270 answers.)
- REQ-9: WHEN the UI shows the GEO Score trend, THE SYSTEM SHALL draw the score line with its 95% band and mark formula, extractor or model version changes on the time axis (NFR-13).
- REQ-10: WHILE a scan is queued or running, THE SYSTEM SHALL show a live scan strip with answers done, total and failed per engine, announced politely to screen readers.
- REQ-11: WHEN the UI shows a grounded Gemini answer, THE SYSTEM SHALL render its Google Search Suggestions next to it (FR-SCN-07).
- REQ-12: WHEN the UI shows a recommendation, THE SYSTEM SHALL show its point range (low–high) on a shared scale, never a single ceiling.

### Layout and navigation
- REQ-13: THE SYSTEM SHALL use a side rail for project navigation on wide screens and a horizontally scrolling tab bar under 860 px, with a visible current-page state and a skip link.
- REQ-22: THE SYSTEM SHALL keep every signed-in page within the screen width from 320 px, in all four languages; below 768 px the app header SHALL move theme, language and sign-out into a menu that closes on Escape, on a tap outside and when focus leaves it.
- REQ-14: THE SYSTEM SHALL render every page without horizontal page scroll from 360 px wide upwards; wide tables scroll inside their own container.

### Motion
- REQ-15: THE SYSTEM SHALL animate only `transform`, `opacity`, canvas drawing or SVG stroke offsets; content SHALL be visible and complete before any animation starts. Exceptions: hover and focus colour changes, and the height of a disclosure the user opens or closes (REQ-21).
- REQ-16: WHILE `prefers-reduced-motion: reduce` is set, THE SYSTEM SHALL show final states without entrance, count-up, sweep or looping animation.
- REQ-17: THE SYSTEM SHALL load chart and animation code only on the pages that use it, client-side and after first paint, so that public pages keep Lighthouse ≥ 90 in all four categories on mobile and desktop (NFR-09).
- REQ-19: WHEN a visitor scrolls down a public page, THE SYSTEM SHALL slide the header out of view, and WHEN they scroll up, reach the top or move keyboard focus into the header, THE SYSTEM SHALL bring it back. WHILE `prefers-reduced-motion: reduce` is set, THE SYSTEM SHALL keep the header in view.
- REQ-20: WHEN a button is hovered or receives keyboard focus, THE SYSTEM SHALL fill it from below with a token colour whose label contrast stays at least 4.5:1; disabled buttons SHALL NOT react.
- REQ-21: THE SYSTEM SHALL show FAQ answers in native disclosures that work without JavaScript and keep the full answer text in the served HTML.
- REQ-23: THE SYSTEM SHALL make signed-in product screens readable at a glance: levels (priority, impact, effort, confidence, sentiment) as a meter or badge whose colour follows its meaning and which also carries a shape or word (REQ-4), languages and engines as compact tags, cards ordered and striped by how much they matter, and counts as an icon with a number; the full wording SHALL stay available to assistive technology and on hover. Choices SHALL use the product's own `Select` (ARIA select-only combobox with arrows, Home/End, type-ahead, Enter/Space, Escape), not the browser's menu, and SHALL apply on change wherever no other input is pending.
- REQ-24: WHILE a visitor with a session views a public page (landing, pricing, blog, legal), THE SYSTEM SHALL offer "My projects" instead of "Sign in" in the header, the hero and the footer, without a database read, so the page stays prerendered and cheap.

### Language
- REQ-18: THE SYSTEM SHALL take every user-facing string of these components from `packages/i18n` in EN, DE, FR and ES; numbers, percentages and dates SHALL be formatted per locale.

## Out of scope
- Computing the GEO Score, its axes and intervals (`geo-score`, core); this spec only displays them.
- The dashboard views' data wiring (Overview, Prompts, Competitors, Cited pages: `dashboard`). This spec delivers the components and applies them to the pages that exist today.
- Logo and isotype artwork beyond a provisional mark; email templates and OG images (follow-up).
- The free-tool landings (FR-FREE-*, launch phase) beyond the shared landing hero.
