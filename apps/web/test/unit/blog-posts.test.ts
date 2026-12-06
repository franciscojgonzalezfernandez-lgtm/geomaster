import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

import { hasCover } from "@/components/blog/cover";
import { routing } from "@/i18n/routing";
import { CLUSTERS, findPost, POSTS, postPaths, postsFor, related, type Post } from "@/lib/blog/posts";

const content = (locale: string, slug: string) => fileURLToPath(new URL(`../../content/blog/${locale}/${slug}.mdx`, import.meta.url));

const post = (id: string, cluster: Post["cluster"], published: string, locales = ["en", "de"] as const): Post => ({
  id,
  cluster,
  published,
  translations: Object.fromEntries(locales.map((l) => [l, { slug: `${id}-${l}`, title: id, description: id, answer: id }])),
});

describe("blog registry (specs/blog)", () => {
  it("has an MDX body for every translation and unique slugs per locale", () => {
    for (const locale of routing.locales) {
      const slugs = postsFor(locale).map((p) => p.slug);
      expect(new Set(slugs).size, locale).toBe(slugs.length);
      for (const slug of slugs) expect(existsSync(content(locale, slug)), `${locale}/${slug}`).toBe(true);
    }
  });

  it("links between posts point to a post that exists in the same locale", () => {
    for (const locale of routing.locales) {
      const slugs = new Set(postsFor(locale).map((p) => p.slug));
      for (const { slug } of postsFor(locale)) {
        const body = readFileSync(content(locale, slug), "utf8");
        for (const [, linkLocale, target] of body.matchAll(/\]\(\/([a-z]{2})\/blog\/([^)#?]+)\)/g)) {
          expect(linkLocale, `${locale}/${slug} → ${target}`).toBe(locale);
          expect(slugs.has(target), `${locale}/${slug} → ${target}`).toBe(true);
        }
      }
    }
  });

  it("has a cover illustration for every post (REQ-14)", () => {
    for (const p of POSTS) expect(hasCover(p.id), p.id).toBe(true);
  });

  it("fills every field, with a meta description of at most 160 characters", () => {
    expect(new Set(POSTS.map((p) => p.id)).size).toBe(POSTS.length);
    for (const p of POSTS) {
      expect(CLUSTERS).toContain(p.cluster);
      expect(p.published).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      for (const [locale, t] of Object.entries(p.translations)) {
        expect(t.slug, `${p.id}/${locale}`).toMatch(/^[a-z0-9]+(-[a-z0-9]+)*$/);
        expect(t.title.trim()).not.toBe("");
        expect(t.answer.trim()).not.toBe("");
        expect(t.description.length, `${p.id}/${locale}`).toBeLessThanOrEqual(160);
      }
    }
  });

  it("links only the locales that have the translation (REQ-3)", () => {
    const posts = [post("a", "playbooks", "2026-12-01", ["en", "de"] as const)];
    expect(postPaths("a", posts)).toEqual({ en: "/en/blog/a-en", de: "/de/blog/a-de" });
    expect(findPost("fr", "a-en", posts)).toBeUndefined();
    expect(findPost("de", "a-de", posts)?.locale).toBe("de");
  });

  it("sorts newest first and keeps related posts in locale, same cluster first (REQ-5)", () => {
    const posts = [
      post("old", "playbooks", "2026-10-01"),
      post("new", "measurement", "2026-12-01"),
      post("mid", "playbooks", "2026-11-01"),
      post("other", "dach", "2026-11-15"),
    ];
    expect(postsFor("en", posts).map((p) => p.id)).toEqual(["new", "other", "mid", "old"]);
    const mid = findPost("en", "mid-en", posts)!;
    expect(related(mid, 2, posts).map((p) => p.id)).toEqual(["old", "new"]);
    expect(related(mid, 3, posts).every((p) => p.locale === "en")).toBe(true);
  });
});
