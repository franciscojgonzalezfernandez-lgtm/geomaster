import { describe, expect, it } from "vitest";

import { routing } from "@/i18n/routing";
import { POSTS } from "@/lib/blog/posts";
import { TERMS, termsFor } from "@/lib/glossary/terms";

describe("GEO glossary (specs/blog REQ-12)", () => {
  it("has unique, anchor-safe ids", () => {
    const ids = TERMS.map((t) => t.id);
    expect(new Set(ids).size).toBe(ids.length);
    for (const id of ids) expect(id).toMatch(/^[a-z0-9-]+$/);
  });

  it("defines every term in every locale", () => {
    for (const term of TERMS) {
      for (const locale of routing.locales) {
        const tr = term.translations[locale];
        expect(tr.term.trim(), `${term.id} ${locale}`).not.toBe("");
        expect(tr.definition.length, `${term.id} ${locale}`).toBeGreaterThan(60);
      }
    }
  });

  it("links only to posts that exist in every locale", () => {
    const ids = new Set(POSTS.map((p) => p.id));
    for (const term of TERMS.filter((t) => t.post)) {
      expect(ids.has(term.post!), term.id).toBe(true);
      const post = POSTS.find((p) => p.id === term.post)!;
      for (const locale of routing.locales) expect(post.translations[locale], `${term.id} ${locale}`).toBeDefined();
    }
  });

  it("sorts terms alphabetically per locale", () => {
    const de = termsFor("de").map((t) => t.term);
    expect(de).toEqual([...de].sort(new Intl.Collator("de", { sensitivity: "base" }).compare));
    expect(termsFor("en")).toHaveLength(TERMS.length);
  });
});
