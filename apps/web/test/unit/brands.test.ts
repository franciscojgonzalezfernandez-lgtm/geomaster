import { describe, expect, it } from "vitest";

import { brandProblem, splitAliases, suggestionRows } from "@/lib/brands";

describe("brands editor (extraction-analysis T10)", () => {
  it("maps the plan limit with its allowed count", () => {
    expect(brandProblem({ status: 422, limit: "competitorsPerDomain", allowed: 5 })).toEqual({ error: "limit", allowed: 5 });
    expect(brandProblem({ properties: { limit: "competitorsPerDomain", allowed: 3 } })).toEqual({ error: "limit", allowed: 3 });
  });

  it("tells an invalid field from one that matches another brand", () => {
    expect(brandProblem({ field: "name", detail: "name must be 1..120 characters" })).toEqual({ error: "name" });
    expect(brandProblem({ field: "domain", detail: "matches a brand already in this project" })).toEqual({ error: "taken" });
    expect(brandProblem({ field: "value", detail: "must contain letters or digits" })).toEqual({ error: "alias" });
    expect(brandProblem({ field: "value", detail: "this brand already has an alias with the same matching key" })).toEqual({ error: "taken" });
    expect(brandProblem({ field: "aliases", detail: "at most 20 aliases per request" })).toEqual({ error: "alias" });
  });

  it("falls back to a generic error", () => {
    expect(brandProblem(undefined)).toEqual({ error: "generic" });
    expect(brandProblem({ field: "brandId" })).toEqual({ error: "generic" });
  });

  it("ticks every proposed competitor and leaves an unknown domain empty (onboarding-agent T6)", () => {
    expect(suggestionRows([{ name: "Board Heroes", domain: "board-heroes.ch" }, { name: "Alpin" }])).toEqual([
      { name: "Board Heroes", domain: "board-heroes.ch", picked: true },
      { name: "Alpin", domain: "", picked: true },
    ]);
    expect(suggestionRows(undefined)).toEqual([]);
  });

  it("splits aliases on commas and new lines", () => {
    expect(splitAliases(" Ride Flumserberg, ride-flumserberg\nRide Flumserberg ,, ")).toEqual(["Ride Flumserberg", "ride-flumserberg"]);
    expect(splitAliases("")).toEqual([]);
  });
});
