import { describe, expect, it } from "vitest";

import { filterSearch, parseFilters, periodFrom, scoreQuery } from "@/lib/filters";
import { shareRows } from "@/lib/overview";

describe("result filters (dashboard T3, REQ-15)", () => {
  it("keeps known values and drops unknown ones", () => {
    expect(parseFilters({ engine: "gemini", locale: "de", topic: "pricing", period: "4w" }, ["de", "en"])).toEqual({
      engine: "gemini",
      locale: "de",
      topic: "pricing",
      period: "4w",
    });
    expect(parseFilters({ engine: "bing", locale: "it", topic: "x", period: "1y" })).toEqual({ period: "12w" });
  });

  it("ignores a language the project does not measure", () => {
    expect(parseFilters({ locale: "fr" }, ["de", "en"]).locale).toBeUndefined();
  });

  it("sends only set filters to core", () => {
    expect(scoreQuery({ period: "12w" })).toEqual({});
    expect(scoreQuery({ engine: "claude", topic: "how_to", period: "all" })).toEqual({ engine: "claude", topic: "how_to" });
  });

  it("maps the period to the history from date", () => {
    const now = new Date("2026-12-04T12:00:00Z");
    expect(periodFrom("4w", now)).toBe("2026-11-06");
    expect(periodFrom("12w", now)).toBe("2026-09-11");
    expect(periodFrom("all", now)).toBeUndefined();
  });

  it("round-trips through the search string and leaves the default period out", () => {
    expect(filterSearch({ period: "12w" })).toBe("");
    const s = filterSearch({ engine: "openai", locale: "en", period: "26w" });
    expect(s).toBe("?engine=openai&locale=en&period=26w");
    expect(parseFilters(Object.fromEntries(new URLSearchParams(s)))).toEqual({ engine: "openai", locale: "en", period: "26w" });
  });
});

describe("share-of-voice rows (dashboard T3, REQ-11)", () => {
  const est = (value: number, sufficient = true) => ({ value, low: value - 4, high: value + 4, n: 80, sufficient });

  it("puts the own brand first and colours the top three rivals", () => {
    const rows = shareRows([
      { name: "A", kind: "competitor", share: est(10) },
      { name: "Me", kind: "own", share: est(30) },
      { name: "B", kind: "competitor", share: est(25) },
      { name: "C", kind: "competitor", share: est(5) },
      { name: "D", kind: "competitor", share: est(20) },
    ]);
    expect(rows.map((r) => [r.name, r.series])).toEqual([
      ["Me", "you"],
      ["B", "rival-1"],
      ["D", "rival-2"],
      ["A", "rival-3"],
      ["C", "neutral"],
    ]);
    expect(rows[0]).toMatchObject({ share: 30, low: 26, high: 34 });
  });

  it("leaves out brands without a value and the range of insufficient ones", () => {
    const rows = shareRows([
      { name: "Me", kind: "own", share: { value: 12, n: 10, sufficient: false } },
      { name: "X", kind: "competitor", share: { n: 0, sufficient: false } },
    ]);
    expect(rows).toEqual([{ name: "Me", share: 12, series: "you" }]);
  });
});
