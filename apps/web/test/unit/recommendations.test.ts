import { describe, expect, it } from "vitest";

import { parseRecFilters, pointsScale, recSearch, statusProblem, statusTargets, templateArgs } from "@/lib/recommendations";

describe("recommendations mapping (recommendations T7)", () => {
  it("offers the lifecycle moves, done only with verification", () => {
    expect(statusTargets("open", true)).toEqual(["in_progress", "done", "dismissed"]);
    expect(statusTargets("open", false)).toEqual(["in_progress", "dismissed"]);
    expect(statusTargets("in_progress", false)).toEqual(["open", "dismissed"]);
    expect(statusTargets("verified", true)).toEqual(["dismissed"]);
    expect(statusTargets("dismissed", false)).toEqual(["open"]);
  });

  it("parses filters and drops unknown or unmeasured values", () => {
    expect(parseRecFilters({ status: "done", locale: "de", engine: "gemini" }, ["de"])).toEqual({ status: "done", locale: "de", engine: "gemini" });
    expect(parseRecFilters({ status: "late", locale: "fr", engine: "bing" }, ["de"])).toEqual({ status: undefined, locale: undefined, engine: undefined });
    expect(recSearch({ status: "open", engine: "claude" })).toBe("?status=open&engine=claude");
    expect(recSearch({})).toBe("");
  });

  it("scales range bars to the largest high end", () => {
    expect(pointsScale([])).toBe(8);
    expect(pointsScale([{ pointsHigh: 3 }, { pointsHigh: 6.5 }])).toBe(8);
    expect(pointsScale([{ pointsHigh: 9.5 }])).toBe(12);
  });

  it("fills template arguments with readable names", () => {
    const names = { topic: (t: string) => `T:${t}`, engine: (e: string) => `E:${e}` };
    expect(templateArgs({ topic: "how_to", competitor: "Heroes" }, names)).toEqual({ topic: "T:how_to", competitor: "Heroes", domain: "", engine: "", brand: "" });
    expect(templateArgs({ engine: "gemini" }, names).engine).toBe("E:gemini");
  });

  it("maps status-change problems to messages", () => {
    expect(statusProblem(409)).toBe("errorTransition");
    expect(statusProblem(403)).toBe("errorPlan");
    expect(statusProblem(500)).toBe("errorGeneric");
  });
});
