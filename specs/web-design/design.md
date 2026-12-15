# web-design — Design

Implements: REQ-1..REQ-18 · Constrained by: ADR-0002, ADR-0003, ADR-0013

## Overview

Direction **B · Prognose** ("forecast room"). Reference prototype: `docs/design/directions/b-prognose.html`
(published for review as a private artifact). The two rejected directions stay in the same folder as
a record of the choice.

- **Thesis:** AI answers change on every ask, like weather. GEOMASTER shows the odds: an estimate,
  its range, and the raw answers as countable dots.
- **Signature moves:** the outlook plume (score line, 95% band, dashed projection fan "if open actions
  land") and the answer radar (live scan: a sweep across three engine sectors, a dot per answer).
- **Shell:** side rail + top bar with filters; cards on a 12-column grid; hairline grids and
  whiskers instead of heavy chrome.

## Tokens (`packages/ui`)

`packages/ui/tokens.css` holds CSS custom properties: light values on `:root`, dark values under
`[data-theme="dark"]` and under `prefers-color-scheme: dark` when no theme is set (dark-first look,
system default respected). `apps/web/src/app/globals.css` imports it and maps tokens into Tailwind v4
`@theme inline`, so components use classes such as `bg-panel`, `text-fg-2`, `border-line`,
`text-you`, `font-display`, `font-data`.

| Group | Tokens |
| --- | --- |
| Ground and surfaces | `bg`, `rail`, `panel`, `panel-2`, `line`, `line-2`, `grid` |
| Text | `fg`, `fg-2`, `fg-3` |
| Data | `you`, `you-ink`, `rival-1` (amber), `rival-2` (orchid), `rival-3` (mint), `neutral` |
| Semantic | `good`, `warn`, `bad` |
| Type | `display` (Saira Condensed), `body` (Barlow), `data` (Azeret Mono) |
| Shape | radius `sm` 6px, `md` 10px; spacing on Tailwind's 4px scale |
| Motion | `dur-fast` 160ms, `dur-mid` 320ms (hover fill, header, disclosure), `dur-base` 800ms, `dur-slow` 1500ms, `ease-out-expo` cubic-bezier(.16,1,.3,1) |

Colour values (dark / light):

| Token | Dark | Light |
| --- | --- | --- |
| bg | #06131A | #EEF4F6 |
| panel | #0B202B | #FFFFFF |
| fg / fg-2 / fg-3 | #E3F3F8 / #A3C2CD / #7C9DA9 | #0A2430 / #33515D / #4F6C78 |
| you | #5CD6FF | #0A6E99 |
| rival-1 / -2 / -3 | #FFB64A / #E58AF0 / #8FE3B0 | #A35F00 / #9B3FB0 / #1E7A4A |
| good / warn / bad | #53D68E / #FFC857 / #FF7F7F | #0B7A43 / #8A5A00 / #B42318 |

A unit test computes WCAG contrast for every text token against `bg` and `panel` in both themes
(REQ-3) so a token change cannot silently break AA.

Fonts load with `next/font/google` (self-hosted at build, `display: swap`, latin + latin-ext subsets),
exposed as `--font-display`, `--font-body`, `--font-data`. Geist is removed.

## Theme switching (REQ-2)

An inline script in `<head>` (a few hundred bytes, runs before paint) reads the `gm-theme` cookie or
`localStorage` and sets `data-theme` on `<html>`; without a stored choice no attribute is set and CSS
follows the system. A small client `ThemeToggle` writes the choice. No flash, no layout shift.

## Components (`apps/web/src/components/ui/`, later lifted into `packages/ui` when shared)

Server components unless marked *client*. All strings come from props or `next-intl`.

| Component | Purpose | REQ |
| --- | --- | --- |
| `Card` | surface with title, sub line, optional action link | 13 |
| `RangeStat` | big estimate + "95% CI a–b" text + CI strip on a 0–100 ruler | 6 |
| `WhiskerRow` | label, weight, dot-and-whisker on a shared scale, value + range | 6 |
| `HitsBar` | answers that name you out of all answers: count written out and one bar, one line per engine | 8 |
| `InsufficientData` | warning badge + "n of 30" text instead of a number | 7 |
| `ShareBars` | horizontal share-of-voice bars with whiskers, "You" tag | 4, 6 |
| `RangeBar` | recommendation point range on a shared scale | 12 |
| `OutlookChart` *client* | canvas plume: line, band, ensemble traces, version markers, projection fan | 9, 15, 16 |
| `ScanRadar` *client* | canvas radar for live scans and the landing hero | 10, 15, 16 |
| `ScanStrip` | live scan strip (counts per engine, `role="status"`), mini radar inside | 10 |
| `SearchSuggestions` | renders Google's search entry point HTML in an isolated container | 11 |
| `SideRail`, `TopBar`, `Segmented` | shell and filters | 13, 14 |
| `ThemeToggle` *client* | theme choice | 2 |

Canvas components: draw once at final state on mount (so content is complete without JS timing),
then animate only when `prefers-reduced-motion` is not set and the element enters the viewport.
They read colours from computed CSS tokens and redraw on theme change and resize (ResizeObserver).
They are loaded with `next/dynamic` and a static SVG or text fallback, and carry `role="img"` with a
text summary (`aria-label`) built from the same data.

Entrance motion is CSS-only where possible (`@starting-style` / keyframes on `transform` and
`opacity`) behind `@media (prefers-reduced-motion: no-preference)`. No GSAP: the prototype's motion
fits in CSS + Web Animations + canvas, which keeps the JS budget small.

## Pages touched by this spec

1. Root layout: fonts, tokens, theme script.
2. Landing (`/[locale]`): hero with headline, domain field (links to sign-in until the free tool
   exists), `ScanRadar` demo labelled as demo data.
3. Sign-in, projects list, new project: restyled forms, buttons, inputs.
4. Project page: app shell (side rail, top bar), `ScanStrip` for active scans, prompt list by topic.
   Results cards render once `geo-score` / `dashboard` provide data; until then the page shows the
   scan history with per-engine progress in the new style.

## Error handling

Canvas or dynamic-import failure falls back to the static summary; the page stays usable without
JS. Missing data shows designed empty states (the message names what will appear and how).

## Cost and limits

None: web only, no new API calls, no LLM.

## Testing strategy

- Vitest: token contrast test (REQ-3); formatter helpers for ranges and counts; `messages.test.ts`
  already checks the four locales have the same keys (REQ-18).
- Playwright: theme toggle persists and has no flash; reduced-motion run shows final values; 360 px
  page has no horizontal scroll (REQ-14).
- Lighthouse CI (existing job) on public pages, mobile and desktop presets (REQ-17).
