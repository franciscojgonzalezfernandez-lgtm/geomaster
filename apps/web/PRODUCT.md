# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

- **Swiss/DACH SME owner** (ski school, hotel, clinic, law office): non-expert, asks "does AI recommend me when people search for my service in my area?". Reads results occasionally, often on a phone, and needs a verdict and a next action, not an analyst console.
- **In-house marketing lead / freelance consultant**: measures per language and engine, prioritises content, reports progress to a boss or client. Reads weekly, on desktop, compares periods.
- **Enterprise head of digital / SEO** (post-launch): share of voice against rivals per market, governance, reporting to management.
- **Anonymous visitor** (landing, free tool): wants "do I show up in ChatGPT?" answered in 30 seconds.

## Product Purpose

GEOMASTER (geo-masterizer.com) measures how ChatGPT, Gemini and Claude mention a brand in answers with web search on, per language (EN, DE, FR, ES) and country/region, turns that into a GEO Score with a confidence interval, recommends actions backed by literal evidence, generates artifacts with RAG and verifies the impact on the next scan. Success: closed beta 2026-12-14, 5 paying customers by 2027-06-30, monthly loss never above CHF 400.

## Positioning

Against GenScore, Peec AI, Otterly: multilingual and local from day one (language + country + city per measurement), statistical honesty made visible (every metric carries a 95% interval; under 30 answers it says "insufficient data" instead of a number), and a verified action loop (recommendation → done → measured before/after).

## Operating Context

- Unit of measure: one answer = prompt × engine × language × run, web search on.
- Scans are weekly; the first scan takes 2 samples per prompt; a rolling window of the last 4 scans feeds the intervals.
- GEO Score 0–100 = 0.35 Presence + 0.20 Prominence + 0.20 Share of voice + 0.15 Authority + 0.10 Technical.
- Prompts are grouped in 6 intent topics: reviews, pricing, use cases, alternatives, how-to, comparison.
- Recommendations lifecycle: Open → In progress → Done → Verified / No impact, with a point range (low–high), never a single ceiling.
- Plans: Free, Starter CHF 59, Pro CHF 169, Premium CHF 690, Enterprise custom (limits only from `packages/plans/plans.json`).

## Capabilities and Constraints

- Web app is Next.js 16 App Router, Tailwind v4, next-intl; UI strings in EN, DE, FR, ES with no literals in components.
- Public pages keep Lighthouse ≥ 90 (Performance, Accessibility, Best Practices, SEO) on mobile and desktop; WCAG 2.1 AA; `prefers-reduced-motion` respected.
- Gemini grounded answers shown in the UI must display Google Search Suggestions.
- The web app never calls an LLM; all data comes from `apps/core` via the OpenAPI contract.
- Every number links to the literal answers behind it; formula, extractor and model versions are marked on trends.
- Undecided: exact logo, isotype, favicon (brand phase deliverables).

## Brand Commitments

- Name GEOMASTER (all caps in wordmark), domain geo-masterizer.com.
- Starting principles from the PRD brand phase: Swiss precision, honest data, clarity for non-experts; convey measurement rigor without looking like an analyst tool.
- Semantic metric colors (good / warning / bad) must pass WCAG AA in light and dark mode; type must fully support DE and FR characters.

## Evidence on Hand

- Dogfooding project rideflumserberg.ch (owner's snowboard school): GenScore baseline mention rate 20 % (scan 2026-09-20). No other real customer data, testimonials, logos or press exist yet; do not fabricate them. Demo data in prototypes must be labelled synthetic.

## Product Principles

1. A number is never shown without its uncertainty, and never shown when the sample is too small.
2. Every insight ends in an action the user can take this week.
3. One answer, one language, one engine: the user can always drill down to the literal answer.
4. Local before global: language and region are first-class, not filters bolted on.
5. Cost discipline is a feature: weekly cadence, hard plan limits.

## Accessibility & Inclusion

WCAG 2.1 AA, reduced-motion alternatives for every animation, colour never the only carrier of meaning (good/warn/bad also carry text or shape).
