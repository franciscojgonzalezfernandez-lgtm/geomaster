import { describe, expect, it } from "vitest";

import { llmsTxt, rssXml, sitemapEntries, xml } from "@/lib/blog/feeds";
import type { Post } from "@/lib/blog/posts";

const BASE = "https://geo-masterizer.com";

const posts: Post[] = [
  {
    id: "a",
    cluster: "playbooks",
    published: "2026-11-01",
    updated: "2026-12-01",
    translations: {
      en: { slug: "a-en", title: "Bots & <robots.txt>", description: "Which bots", answer: "Let them in." },
      de: { slug: "a-de", title: "Bots", description: "Welche Bots", answer: "Reinlassen." },
    },
  },
  {
    id: "b",
    cluster: "fundamentals",
    published: "2026-12-03",
    translations: { en: { slug: "b-en", title: "GEO", description: "What GEO is", answer: "GEO is…" } },
  },
];

describe("blog feeds (specs/blog REQ-6..8)", () => {
  it("escapes XML special characters", () => {
    expect(xml(`a & <b> "c" 'd'`)).toBe("a &amp; &lt;b&gt; &quot;c&quot; &apos;d&apos;");
  });

  it("builds an RSS feed for one locale, newest first, escaped", () => {
    const rss = rssXml("en", BASE, { title: "GEO blog", description: "Guides" }, posts);
    expect(rss.startsWith('<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"')).toBe(true);
    expect(rss).toContain(`<atom:link href="${BASE}/en/blog/rss.xml" rel="self"`);
    expect(rss).toContain("<title>Bots &amp; &lt;robots.txt&gt;</title>");
    expect(rss.indexOf("/en/blog/b-en")).toBeLessThan(rss.indexOf("/en/blog/a-en"));
    expect(rss).toContain("<pubDate>Sun, 01 Nov 2026 00:00:00 GMT</pubDate>");
    expect(rss).toContain("<lastBuildDate>Thu, 03 Dec 2026 00:00:00 GMT</lastBuildDate>");
    expect(rss).not.toContain("a-de");
  });

  it("lists pages in every locale and posts with only their real translations", () => {
    const entries = sitemapEntries(BASE, posts);
    expect(entries.filter((e) => e.url.endsWith("/blog"))).toHaveLength(4);
    expect(entries.filter((e) => e.url.endsWith("/glossary"))).toHaveLength(4);
    expect(entries.filter((e) => e.url.endsWith("/compare"))).toHaveLength(4);
    expect(entries.find((e) => e.url === `${BASE}/fr/compare/geomaster-vs-otterly`)?.alternates?.languages?.de).toBe(`${BASE}/de/compare/geomaster-vs-otterly`);
    expect(entries.filter((e) => e.url.endsWith("/pricing"))).toHaveLength(4);
    const a = entries.find((e) => e.url === `${BASE}/de/blog/a-de`);
    expect(a?.lastModified).toBe("2026-12-01");
    expect(a?.alternates?.languages).toEqual({ en: `${BASE}/en/blog/a-en`, de: `${BASE}/de/blog/a-de` });
    expect(entries.some((e) => e.url.includes("/fr/blog/"))).toBe(false);
  });

  it("writes llms.txt with a section per locale that has posts", () => {
    const txt = llmsTxt(BASE, "Measure AI visibility.", posts);
    expect(txt.startsWith("# GEOMASTER\n\n> Measure AI visibility.")).toBe(true);
    expect(txt).toContain(`- [GEO](${BASE}/en/blog/b-en): GEO is…`);
    expect(txt).toContain("## Blog (Deutsch)");
    expect(txt).toContain(`- [GEOMASTER vs Peec AI](${BASE}/en/compare/geomaster-vs-peec-ai)`);
    expect(txt).toContain(`- [Glossary](${BASE}/en/glossary)`);
    expect(txt).toContain(`- [Pricing](${BASE}/en/pricing)`);
    expect(txt).not.toContain("## Blog (Français)");
  });
});
