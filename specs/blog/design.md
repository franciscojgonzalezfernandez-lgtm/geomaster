# Blog and public SEO/GEO pages — Design

Implements: REQ-1..14 · Constrained by: ADR-0002, ADR-0011

## Overview

MDX files compiled by `@next/mdx` at build time. A typed registry (`src/lib/blog/posts.ts`) is the single list of posts: one entry per article (shared `id`, cluster, dates), with per-locale slug, title, description and quick answer. The registry drives the index, `generateStaticParams`, hreflang, related posts, RSS, sitemap and `llms.txt`, so nothing reads the filesystem at runtime.

## Components and interfaces

| Piece | Path |
| --- | --- |
| Post bodies | `apps/web/content/blog/<locale>/<slug>.mdx` |
| Registry + helpers | `src/lib/blog/posts.ts` (`postsFor(locale)`, `findPost(locale, slug)`, `alternatesFor(post)`, `related(post, locale)`) |
| MDX element styles | `src/mdx-components.tsx` (tokens only, `ui` classes) |
| Public header/footer | `src/components/site-header.tsx`, `src/components/site-footer.tsx` (landing reuses them) |
| Index | `src/app/[locale]/blog/page.tsx` |
| Post | `src/app/[locale]/blog/[slug]/page.tsx` (`dynamicParams = false`) |
| RSS | `src/app/[locale]/blog/rss.xml/route.ts` |
| Sitemap, robots, llms.txt | `src/app/sitemap.ts`, `src/app/robots.ts`, `src/app/llms.txt/route.ts` |

Clusters: `fundamentals`, `measurement`, `playbooks`, `sectors`, `dach`, `comparisons`.

## Cover images (REQ-14)

`src/components/blog/cover.tsx` draws one illustration per post id in SVG, with no text inside, so one picture serves all four locales. The page renders it inline with the design tokens as colours (it follows light/dark, adds no request and no layout shift) and hides it from assistive tech, since the title carries the meaning. `blog/[slug]/opengraph-image.tsx` renders the same artwork with the dark token values plus the cluster and the localized title as a 1200×630 PNG, prerendered per locale and slug. The BlogPosting JSON-LD points `image` at it. A unit test fails when a registered post has no cover.

## Content plan (first 12 posts, all four locales)

Own articles, inspired by the questions GenScore's blog answers, written for Swiss/DACH SMEs:

1. What GEO is and how it differs from SEO (fundamentals)
2. Does ChatGPT recommend my business? Three ways to check (fundamentals)
3. Why AI gives a different list every time, and how to measure it anyway (measurement)
4. The GEO Score: five axes and a confidence range (measurement)
5. Choosing the prompts to track (measurement)
6. Which AI bots to let in through robots.txt (playbooks)
7. llms.txt: a practical guide (playbooks)
8. Structured data and AI citations (playbooks)
9. How to make a comparison page AI will cite (playbooks)
10. GEO for local businesses and tourism in Switzerland (dach)
11. Multilingual GEO: DE, FR and EN answers differ (dach)
12. How to choose a GEO tool: seven questions (comparisons; named, sourced comparisons follow in T7)

## Error handling

Unknown locale or slug → `notFound()` in the page (Cache Components forbids `dynamicParams`). With Partial Prefetching the first request for an unknown slug may stream a 404 page with status 200 and `<meta name="robots" content="noindex">`, which keeps it out of the index; later requests return 404.

## Testing strategy

- Unit (vitest): registry invariants — every entry has an MDX file per listed locale, slugs unique per locale, required fields set, related posts stay in locale and cluster.
- Unit: message key parity (existing `messages.test.ts`).
- Lighthouse CI (`apps/web/lighthouserc.json`, mobile and desktop): `/en/blog`, `/de/blog/was-ist-geo`, `/fr/blog/guide-llms-txt` (post with cover), `/es/glossary` and `/en/compare/geomaster-vs-otterly`.
