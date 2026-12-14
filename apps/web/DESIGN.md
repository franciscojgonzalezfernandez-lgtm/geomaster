---
name: GEOMASTER
description: AI answer visibility for Swiss/DACH brands, shown like a forecast. Every number carries its range.
colors:
  you: "#0a6e99"
  you-dark: "#5cd6ff"
  you-ink: "#ffffff"
  you-ink-dark: "#03202b"
  rival-1: "#a35f00"
  rival-1-dark: "#ffb64a"
  rival-2: "#9b3fb0"
  rival-2-dark: "#e58af0"
  rival-3: "#1e7a4a"
  rival-3-dark: "#8fe3b0"
  neutral-series: "#6b8691"
  neutral-series-dark: "#5e7f8b"
  good: "#0b7a43"
  good-dark: "#53d68e"
  warn: "#8a5a00"
  warn-dark: "#ffc857"
  bad: "#b42318"
  bad-dark: "#ff7f7f"
  chart-paper: "#eef4f6"
  forecast-room: "#06131a"
  rail: "#e2ecf0"
  rail-dark: "#081b24"
  panel: "#ffffff"
  panel-dark: "#0b202b"
  panel-2: "#f4f8fa"
  panel-2-dark: "#0f2935"
  line: "rgb(10 50 70 / 0.12)"
  line-dark: "rgb(120 205 235 / 0.13)"
  line-2: "rgb(10 50 70 / 0.24)"
  line-2-dark: "rgb(120 205 235 / 0.26)"
  grid: "rgb(10 50 70 / 0.06)"
  grid-dark: "rgb(120 205 235 / 0.07)"
  fg: "#0a2430"
  fg-dark: "#e3f3f8"
  fg-2: "#33515d"
  fg-2-dark: "#a3c2cd"
  fg-3: "#4f6c78"
  fg-3-dark: "#7c9da9"
typography:
  display-hero:
    fontFamily: "Saira Condensed, Arial Narrow, system-ui, sans-serif"
    fontSize: "clamp(48px, 6vw, 72px)"
    fontWeight: 700
    lineHeight: 0.95
  display-numeral:
    fontFamily: "Saira Condensed, Arial Narrow, system-ui, sans-serif"
    fontSize: "96px"
    fontWeight: 700
    lineHeight: 1
    letterSpacing: "-0.025em"
  headline:
    fontFamily: "Saira Condensed, Arial Narrow, system-ui, sans-serif"
    fontSize: "30px"
    fontWeight: 700
    letterSpacing: "0.025em"
  title:
    fontFamily: "Saira Condensed, Arial Narrow, system-ui, sans-serif"
    fontSize: "20px"
    fontWeight: 700
    letterSpacing: "0.025em"
  body:
    fontFamily: "Barlow, system-ui, -apple-system, Segoe UI, sans-serif"
    fontSize: "16px"
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: "Barlow, system-ui, sans-serif"
    fontSize: "14px"
    fontWeight: 600
  data:
    fontFamily: "Azeret Mono, ui-monospace, SFMono-Regular, Menlo, monospace"
    fontSize: "12px"
    fontWeight: 500
    fontFeature: "tnum"
rounded:
  sm: "6px"
  md: "10px"
spacing:
  gutter-mobile: "16px"
  gutter-desktop: "24px"
  card: "16px"
  card-form: "24px"
components:
  button-primary:
    backgroundColor: "{colors.you}"
    textColor: "{colors.you-ink}"
    typography: "{typography.label}"
    rounded: "{rounded.sm}"
    padding: "8px 16px"
  button-secondary:
    backgroundColor: "transparent"
    textColor: "{colors.fg}"
    typography: "{typography.label}"
    rounded: "{rounded.sm}"
    padding: "8px 16px"
  button-primary-hover:
    backgroundColor: "{colors.fg}"
    textColor: "{colors.bg}"
  button-secondary-hover:
    backgroundColor: "{colors.you}"
    textColor: "{colors.you-ink}"
  input:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.fg}"
    rounded: "{rounded.sm}"
    padding: "8px 12px"
  card:
    backgroundColor: "{colors.panel}"
    rounded: "{rounded.md}"
    padding: "{spacing.card}"
  chip:
    backgroundColor: "transparent"
    textColor: "{colors.fg-2}"
    typography: "{typography.data}"
    rounded: "{rounded.sm}"
    padding: "2px 8px"
  rail-item-active:
    backgroundColor: "{colors.panel-2}"
    textColor: "{colors.fg}"
    rounded: "{rounded.sm}"
    padding: "8px 12px"
---

# Design System: GEOMASTER

Source of truth for values: `packages/ui/tokens.css` (as `--gm-*` custom properties), mapped to Tailwind
utilities in `apps/web/src/app/globals.css` (`bg-panel`, `text-fg-2`, `border-line`, `text-you`,
`font-display`, `font-data`…). Shared class lists live in `apps/web/src/components/ui/styles.ts`.
The spec is `specs/web-design/`; the direction contract is in `.impeccable/surfaces/`. Keys ending in
`-dark` above are the dark-theme value of the same token, not separate tokens.

## Overview

**Creative North Star: "The Forecast Room"**

AI answers behave like weather: ask twice, get two answers. GEOMASTER reads them the way a
meteorological service reads an ensemble. Every estimate is shown with its 95% range, every answer is
a countable dot, and trends are plumes, not single lines. The room has two lights: chart paper by day
(cool white-blue ground, ink-teal text) and a deep slate-teal room at night, where the "you" series
glows cyan.

Density is calm, not sparse. A non-expert SME owner should get the verdict in seconds (big numeral,
range bar, dots), and a marketing lead should find the exact counts printed next to every graphic.
Graphics never stand alone: each one has the same numbers as text, a key, or a screen-reader table.
The system refuses the SaaS default of a row of KPI tiles over a grey card grid.

**Key Characteristics:**
- One data colour for the brand being measured ("you"); rivals get amber, orchid and mint.
- Condensed display face for numerals and headings, plain humanist sans for reading, monospace for data.
- Hairline grids and rulers instead of shadows; depth comes from panel tone.
- Intervals everywhere: whiskers, shaded bands, range bars, the projection fan.
- Motion where data arrives or is revealed, drawn on canvas or with opacity, and as short feedback to the
  visitor (button fill, public header, FAQ disclosure); never needed to read the page.

## Colors

A cool, low-chroma teal neutral scale carrying one saturated data hue, with three rival hues and three
semantic colours, each tuned per theme for WCAG AA.

### Primary
- **Forecast Cyan / Deep Sea Blue** (`#5cd6ff` dark, `#0a6e99` light), token `you`: the measured brand
  in every chart (score line, filled dots, own share bar), the primary button, focus outlines, text
  selection, and the active rail marker. Ink on it is `you-ink` (`#03202b` dark, `#ffffff` light).

### Secondary (data series)
- **Amber** (`#ffb64a` / `#a35f00`), **Orchid** (`#e58af0` / `#9b3fb0`), **Mint** (`#8fe3b0` / `#1e7a4a`),
  tokens `rival-1..3`: competitors, in that order. **Slate** (`#5e7f8b` / `#6b8691`), token `neutral`:
  "others", answers that do not name the brand (hollow dots).

### Semantic
- **Good** (`#53d68e` / `#0b7a43`), **Warn** (`#ffc857` / `#8a5a00`), **Bad** (`#ff7f7f` / `#b42318`):
  verified impact, insufficient data, failed answers and form errors. Always paired with a word or icon.

### Neutral
- **Forecast Room** (`#06131a`) / **Chart Paper** (`#eef4f6`), token `bg`: page ground.
- **Rail** (`#081b24` / `#e2ecf0`): top bar and side rail.
- **Panel** (`#0b202b` / `#ffffff`) and **Panel 2** (`#0f2935` / `#f4f8fa`): cards; hover and selected rows.
- **Lines** `line` (12–13% alpha), `line-2` (24–26% alpha), `grid` (6–7% alpha): borders, input strokes,
  chart grids and the chart-paper page grid.
- **Text** `fg` (`#e3f3f8` / `#0a2430`), `fg-2` (`#a3c2cd` / `#33515d`), `fg-3` (`#7c9da9` / `#4f6c78`):
  primary, secondary, tertiary (captions, axis labels). `fg-3` still passes AA on panel and ground.

### Named Rules
**The One Voice Rule.** Cyan means "you". Never use `you` for decoration, links or rivals; a chart has
exactly one `you` series.

**The Never Colour Alone Rule.** Filled vs hollow dots, a "You" tag on the own bar, failure counts as
text, warning icon plus word. A colour-blind reader loses nothing (REQ-4).

## Typography

**Display Font:** Saira Condensed 600/700 (fallback Arial Narrow)
**Body Font:** Barlow 400–700 (fallback system-ui)
**Data Font:** Azeret Mono (fallback ui-monospace), tabular numerals

**Character:** a condensed instrument face for numbers and headings, like the readout of a weather
station, next to a friendly, legible sans for sentences. All three are self-hosted with `next/font`,
subsets latin + latin-ext (DE and FR diacritics).

### Hierarchy
- **Display hero** (700, 48 → 72px, line-height 0.95, uppercase, balanced): landing headline only; its
  second sentence is set in `you`.
- **Display numeral** (700, 72 → 96px, tight tracking): the one big estimate on a card (GEO Score).
- **Headline** (700, 30px, wide tracking 0.025em): page titles (`ui.h1`).
- **Title** (700, 20px, wide tracking): card and section titles (`ui.h2`).
- **Body** (400, 16px, 1.5): prose, ledes up to ~34em; `fg-2` for secondary prose.
- **Label** (600, 14px): buttons, rail items, form labels.
- **Data** (500, 10–14px, tabular): counts, ranges ("95% CI 26–38"), axis ticks, chips, input values for domains.

### Named Rules
**The Readout Rule.** Numbers that are data use `font-data` or the display numeral, never body text, so
columns of counts line up (`tabular-nums` on `.font-data`, tables and progress).

## Layout

- App: sticky top bar (h 56px), content max width 1320px with 16px (mobile) / 24px (≥ 640px) gutters.
  The project rail is a horizontal scroll strip under the bar below 860px and a sticky left column
  from 860px (the `rail:` breakpoint).
- Public pages: max width 1152px; the landing hero is one column below 1024px and `1.1fr 1fr` (copy |
  radar) from 1024px. Sign-in is a single 384px column centred on the chart-paper grid.
- Chart-paper ground (`ui.paper`): 48px hairline grid in `grid` on public pages only.
- Rhythm is the Tailwind 4px scale: 8–12px inside components, 16px card padding (24px for form cards),
  24px between sections. Nothing may scroll horizontally at 360px (REQ-14).

## Elevation & Depth

Flat. There are no drop shadows; depth is tonal (ground → rail → panel → panel-2) and drawn with
hairlines. The only glows are data glows on dark ground: the score line and the radar sweep blur in
`you` so the series reads as light in a dark room. The sticky top bar uses `rail` at 90% with a backdrop
blur.

**The Hairline Rule.** Separate with a 1px `line` border or a ruler, never with a shadow.

## Shapes

Gently squared: 6px (`rounded-sm`) for buttons, inputs, chips and rail items; 10px (`rounded-md`) for
cards. Data marks are round (dots, blips, range-bar caps) and whiskers are straight 1–2px strokes.
The theme toggle's inner buttons use 4px so they nest inside the 6px frame.

## Components

### Buttons
- **Shape:** gently squared (6px).
- **Primary** (`ui.buttonPrimary`): `you` fill, `you-ink` text, 14px semibold, 8px × 16px; hover and
  keyboard focus fill it from below with `fg` (label `bg`) over `dur-mid`; disabled 60% opacity, not-allowed cursor.
- **Secondary** (`ui.buttonSecondary`): transparent with a `line-2` stroke, `fg` text; hover and
  keyboard focus fill it from below with `you` (label `you-ink`).
- **Focus:** global `:focus-visible` outline, 2px `you`, offset 3px.

### Chips
- **Style** (`ui.chip`): `line-2` stroke, `fg-2` data text 12px; status of a project or scan, beta notice.

### Badges, tags and icons
- **Badge** (`Badge`): full-round tint (10%) of `good`, `warn`, `bad`, `you` or `line` with an icon and a word; state and counts.
- **Tag** (`Tag`): compact data-type value (DE, ChatGPT); `gone` strikes it through in `bad`.
- **Stripe** (`STRIPE`): 4px left edge on a card that says how much it matters; most critical cards come first.
- **Icons** (`Icon`, `IconTile`): own 24px line set, always next to a word. Tiles take one tint per kind of feature: measuring `you`, knowing `rival-1`, acting `good`, people `rival-2`. Outside charts only.
- **Coverage dial** (`CoverageDial`): one sector per AI engine, one ring per language, lit where a plan measures; dashed `bad` where a smaller plan stops.

### Cards
- **Corner:** 10px. **Background:** `panel`. **Border:** 1px `line`. **Padding:** 16px (24px for forms).
  No shadow.

### Inputs / Fields
- **Style** (`ui.input`): `panel` fill, `line-2` stroke, 6px, 8px × 12px; placeholders `fg-3`.
- **Focus:** the stroke turns `you` (no outline). Domain fields set the value in `font-data`.
- **Error:** `ui.error` text in `bad` with `role="alert"`; form-level errors sit in a `bad/10` panel.

### Navigation
- **Top bar** (`AppHeader`): logo, Projects link, theme toggle, language select, sign out.
- **Project rail** (`ProjectRail`): rail items 14px `fg-2`; hover `panel-2`; current page `panel-2` plus a
  2px `you` inset marker (bottom edge on mobile, left edge from 860px).
- **Theme toggle:** segmented system / light / dark with `aria-pressed`; a head script sets
  `data-theme` before paint, so there is no flash.

### Range Stat (signature)
Display numeral, "95% CI low–high" in data type, and the interval as a `you/30` box with `you` caps on
a 0–max ruler with a `fg` tick for the estimate.

### Whisker Row and Range Bar
One row per axis or action: label, a dot at the estimate with whiskers to the 95% bounds on a shared
scale, value and range printed at the right. Range Bar shows a low–high point range as a rounded
`you` bar ("+3 to +6 pts"), never a single ceiling.

### Dot Matrix
Answers as countable dots per engine: filled `you` names the brand, hollow `neutral` does not; capped at
`MAX_DOTS` with the exact count printed under it. Below 30 answers, `InsufficientData` replaces the
number with a warn icon and "Not enough data".

### Share Bars
Share of voice per brand on one scale with whiskers; the own bar is `you` and carries a "You" tag.

### Scan Radar and Scan Strip (signature, client canvas)
One sector per engine, a filled blip per finished answer, a hollow `bad` blip per failure. The final
state is drawn on mount; the sweep (4.2s lap, fading trail) runs only while the scan is active, on
screen and motion is allowed. The strip next to it is a polite live region with per-engine counts and
done/failed bars. The landing hero shows it on demo data, labelled "Demo data".

### Outlook (signature, client canvas)
GEO Score line in `you` with its 95% band (20% alpha), faint ensemble traces, dashed version-change
markers, and a dashed projection fan with its range label. On first view (motion allowed) the traces
fade in and a highlight runs along the line once in 1.5s. A key and a screen-reader table carry the
same numbers.

### Search Suggestions
Google's search entry point HTML for grounded Gemini answers, unchanged, inside a sandboxed iframe
(no scripts, no same-origin) under a small "Google Search Suggestions" label; its scheme follows the
theme.

### Transactional email
The magic-link email uses the light palette as literal values (Chart Paper ground, white panel with a
10px border, `you` button with white ink, `fg-2`/`fg-3` text) and a narrow system sans for the wordmark,
since mail clients drop variables and web fonts.

## Do's and Don'ts

### Do:
- **Do** print every estimate with its 95% range ("95% CI 26–38") and show "Not enough data" under 30
  answers instead of a number.
- **Do** take every colour from a token (`bg-panel`, `text-fg-3`, `--gm-you` on canvas via
  `getComputedStyle`) so both themes stay correct; redraw canvases on theme change.
- **Do** load canvas components with `next/dynamic` (`ssr: false`) from a `*-lazy.tsx` wrapper whose
  box is sized in CSS, so nothing shifts when the chunk arrives (REQ-17).
- **Do** draw the final state first and animate only `transform`, `opacity` or canvas, once, when in
  view; with `prefers-reduced-motion: reduce`, show the final state only.
- **Do** keep `aria-hidden` on canvases and put the label, live counts or a table in the DOM.
- **Do** keep public pages at Lighthouse ≥ 90 in all four categories, mobile and desktop.

### Don't:
- **Don't** use raw Tailwind palette colours (`neutral-*`, `red-*`, `white`) or hex values in components.
- **Don't** add drop shadows or gradients to panels; depth is tonal plus hairlines.
- **Don't** use `you` for anything other than the measured brand and the primary action.
- **Don't** build a row of KPI tiles over a grey card grid; lead with one estimate and its range.
- **Don't** rely on colour alone: pair it with fill vs hollow, a tag, an icon or a printed number.
- **Don't** restyle Google's search suggestion markup or put it outside its sandboxed frame.
