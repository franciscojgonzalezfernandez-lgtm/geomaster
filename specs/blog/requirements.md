# Blog and public SEO/GEO pages — Requirements

Traces to: FR-BLOG-01..03, FR-FREE-01 (links only), NFR-08, NFR-09 · Constrained by: ADR-0002, ADR-0011

Benchmark: GenScore's blog (genscore.es/blog, 49 posts on 2026-12-05) runs five clusters (Fundamentos GEO, Metodología y medición, Playbooks, GEO por sector, Comparativas), a featured post, an RSS feed, a glossary, comparison pages and "Qué es GEO" landing. Every post ends with a free-tool or sign-up CTA and a "keep reading" block in the same cluster. GEOMASTER keeps that structure, writes its own articles in EN, DE, FR and ES, and adds a GEO DACH cluster.

## User stories

- As a Swiss SME owner searching "does ChatGPT recommend my business", I want a clear article in my language so that I understand the problem and try GEOMASTER.
- As a marketing lead, I want methodology articles with sources so that I trust how GEOMASTER measures.
- As GEOMASTER, I want every public page to be easy for search engines and AI assistants to read and cite, so that our own GEO Score grows (dogfooding).

## Acceptance criteria (EARS)

- REQ-1: THE SYSTEM SHALL serve a blog index at `/<locale>/blog` for EN, DE, FR and ES, grouping posts by cluster (Fundamentals, Measurement, Playbooks, By sector, GEO DACH, Comparisons) with the newest post featured.
- REQ-2: THE SYSTEM SHALL serve each post at `/<locale>/blog/<slug>`, statically generated from `apps/web/content/blog/<locale>/<slug>.mdx` (ADR-0011).
- REQ-3: WHEN a post exists in several locales, THE SYSTEM SHALL link the translations with `hreflang` alternates and `x-default`, using each locale's own slug; a locale without the translation is omitted, not linked to a 404.
- REQ-4: Each post page SHALL carry a unique title and meta description, a canonical URL, Open Graph tags, and JSON-LD `BlogPosting` and `BreadcrumbList`.
- REQ-5: Each post SHALL open with a short "quick answer" summary (the passage AI assistants quote) and end with a call to action towards the free check or sign-in, and a "keep reading" list of up to 3 other posts in the same locale, same cluster first.
- REQ-6: THE SYSTEM SHALL publish an RSS 2.0 feed per locale at `/<locale>/blog/rss.xml`.
- REQ-7: THE SYSTEM SHALL publish `sitemap.xml` (every public page and post, with language alternates) and `robots.txt` that allows search and AI crawlers on public pages, disallows app routes, and points to the sitemap.
- REQ-8: THE SYSTEM SHALL publish `/llms.txt` listing the product summary and the blog posts per locale.
- REQ-9: All UI strings on blog pages come from `packages/i18n` in the four locales; article bodies are MDX per locale.
- REQ-10: Blog pages SHALL score ≥ 90 in all four Lighthouse categories, mobile and desktop, and ship no client JavaScript beyond the shared layout.
- REQ-11: IF a post slug does not exist for the requested locale, THEN THE SYSTEM SHALL return 404.
- REQ-12: THE SYSTEM SHALL serve a glossary of GEO terms at `/<locale>/glossary` with `DefinedTermSet` JSON-LD.
- REQ-13: THE SYSTEM SHALL serve comparison pages at `/<locale>/compare/<slug>` (GEOMASTER vs named tools), honest and dated, with sources.
- REQ-14: Every post SHALL have a cover illustration shown on its card, on the featured card and at the top of the post, and a 1200×630 share image (Open Graph and Twitter) with the localized title. The JSON-LD BlogPosting SHALL reference that image.

## Out of scope

- CMS or editorial UI (ADR-0011 revisits it).
- The free tool itself (spec `free-tool`); the blog only links to it, or to sign-in until it exists.
- Newsletter sign-up.
- Italian.
