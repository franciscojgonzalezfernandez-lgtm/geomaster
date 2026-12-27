import type { MetadataRoute } from "next";

import { routing, type AppLocale } from "@/i18n/routing";
import { compareSlug, TOOLS } from "@/lib/compare/tools";
import { CHECK_ENGINES, freeToolPublished } from "@/lib/free-tool/engines";
import { LEGAL_PAGES } from "@/lib/legal";

import { POSTS, postPaths, postsFor, type Post } from "./posts";

/** Escapes text for XML element content and attributes. */
export function xml(text: string): string {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&apos;");
}

/** RFC 822 date for RSS from an ISO date (YYYY-MM-DD, read as UTC midnight). */
const rfc822 = (iso: string) => new Date(`${iso}T00:00:00Z`).toUTCString();

/** RSS 2.0 feed of one locale's posts, newest first (specs/blog REQ-6). */
export function rssXml(
  locale: AppLocale,
  base: string,
  channel: { title: string; description: string },
  posts: Post[] = POSTS,
): string {
  const items = postsFor(locale, posts);
  const self = `${base}/${locale}/blog/rss.xml`;
  const lastBuild = items.map((p) => p.updated ?? p.published).sort().at(-1);
  const body = items
    .map((p) => {
      const url = `${base}/${locale}/blog/${p.slug}`;
      return `<item><title>${xml(p.title)}</title><link>${url}</link><guid isPermaLink="true">${url}</guid><pubDate>${rfc822(p.published)}</pubDate><description>${xml(p.description)}</description></item>`;
    })
    .join("");
  return (
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<rss version="2.0" xmlns:atom="http://www.w3.org/2005/Atom"><channel>` +
    `<title>${xml(channel.title)}</title><link>${base}/${locale}/blog</link><description>${xml(channel.description)}</description>` +
    `<language>${locale}</language>${lastBuild ? `<lastBuildDate>${rfc822(lastBuild)}</lastBuildDate>` : ""}` +
    `<atom:link href="${self}" rel="self" type="application/rss+xml"/>${body}</channel></rss>`
  );
}

/** Every public page (home, blog, glossary) and post with its language alternates (REQ-7). */
export function sitemapEntries(base: string, posts: Post[] = POSTS): MetadataRoute.Sitemap {
  const all = (path: string) => Object.fromEntries(routing.locales.map((l) => [l, `${base}/${l}${path}`]));
  const pages = ["", "/pricing", "/blog", "/glossary", "/compare", ...(freeToolPublished() ? CHECK_ENGINES.map((e) => `/check/${e.slug}`) : []), ...LEGAL_PAGES.map((page) => `/legal/${page}`)].flatMap((path) =>
    routing.locales.map((l) => ({ url: `${base}/${l}${path}`, alternates: { languages: all(path) } })),
  );
  const articles = posts.flatMap((post) => {
    const paths = postPaths(post.id, posts);
    const languages = Object.fromEntries(Object.entries(paths).map(([l, p]) => [l, `${base}${p}`]));
    return Object.values(paths).map((p) => ({
      url: `${base}${p}`,
      lastModified: post.updated ?? post.published,
      alternates: { languages },
    }));
  });
  const comparisons = TOOLS.flatMap((tool) => {
    const path = `/compare/${compareSlug(tool)}`;
    return routing.locales.map((l) => ({ url: `${base}/${l}${path}`, lastModified: tool.checked, alternates: { languages: all(path) } }));
  });
  return [...pages, ...articles, ...comparisons];
}

const LANGUAGE: Record<AppLocale, string> = { en: "English", de: "Deutsch", fr: "Français", es: "Español" };

/** llms.txt (llmstxt.org): what GEOMASTER is, then the posts per locale with their quick answers (REQ-8). */
export function llmsTxt(base: string, summary: string, posts: Post[] = POSTS): string {
  const sections = routing.locales
    .map((l) => {
      const items = postsFor(l, posts);
      if (items.length === 0) return "";
      const lines = items.map((p) => `- [${p.title}](${base}/${l}/blog/${p.slug}): ${p.answer}`);
      return `## Blog (${LANGUAGE[l]})\n\n${lines.join("\n")}\n`;
    })
    .filter(Boolean);
  return [
    `# GEOMASTER\n`,
    `> ${summary}\n`,
    `GEOMASTER asks ChatGPT, Gemini and Claude a brand's customer questions every week, in English, German, French and Spanish, and reports how often each assistant names the brand, with a 95% confidence range. It serves Swiss and DACH businesses.\n`,
    `## Pages\n\n- [Home](${base}/en): product overview\n- [Pricing](${base}/en/pricing): Free, Starter, Pro, Premium and Enterprise plans, priced in CHF, monthly or yearly (also /de, /fr, /es)\n- [Blog](${base}/en/blog): guides and methods on GEO (also /de, /fr, /es)\n- [Glossary](${base}/en/glossary): definitions of GEO terms (also /de, /fr, /es)\n`,
    `## Comparisons\n\n${TOOLS.map((tool) => `- [GEOMASTER vs ${tool.name}](${base}/en/compare/${compareSlug(tool)}): ${tool.summary.en} Facts checked ${tool.checked}.`).join("\n")}\n`,
    ...sections,
  ].join("\n");
}
