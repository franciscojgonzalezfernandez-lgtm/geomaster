import { getPlan } from "@geomaster/plans";
import { describe, expect, it } from "vitest";

import { routing } from "@/i18n/routing";
import { compareSlug, findTool, GEOMASTER, ROWS, text, TOOLS } from "@/lib/compare/tools";

describe("comparison pages (specs/blog REQ-13)", () => {
  it("gives every tool a unique slug that resolves back to it", () => {
    const slugs = TOOLS.map(compareSlug);
    expect(new Set(slugs).size).toBe(slugs.length);
    for (const tool of TOOLS) expect(findTool(compareSlug(tool))).toBe(tool);
    expect(findTool("geomaster-vs-nobody")).toBeUndefined();
  });

  it("dates every tool and cites only https sources from its own domain", () => {
    for (const tool of TOOLS) {
      expect(tool.checked, tool.id).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      expect(tool.sources.length, tool.id).toBeGreaterThan(0);
      const host = new URL(tool.url).hostname.replace(/^www\./, "");
      for (const s of tool.sources) {
        expect(s.url.startsWith("https://"), s.url).toBe(true);
        expect(new URL(s.url).hostname.replace(/^www\./, ""), s.url).toBe(host);
      }
    }
  });

  it("fills every row and summary in every locale", () => {
    for (const locale of routing.locales) {
      for (const row of ROWS) {
        expect(text(GEOMASTER[row], locale).trim(), `geomaster ${row} ${locale}`).not.toBe("");
        for (const tool of TOOLS) expect(text(tool.facts[row], locale).trim(), `${tool.id} ${row} ${locale}`).not.toBe("");
      }
      for (const tool of TOOLS) expect(tool.summary[locale].length, `${tool.id} ${locale}`).toBeGreaterThan(100);
    }
  });

  it("reads GEOMASTER prices from packages/plans", () => {
    expect(text(GEOMASTER.price, "en")).toContain(`CHF ${getPlan("starter").priceChfMonthly}/month`);
  });
});
