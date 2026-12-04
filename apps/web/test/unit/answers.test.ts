import { describe, expect, it } from "vitest";

import { answersHref, highlight, parseAnswerFilters } from "@/lib/answers";

const ID = "0b7e7f0a-1c2d-4e5f-8a9b-0c1d2e3f4a5b";

describe("answer filters (dashboard T5, REQ-17)", () => {
  it("keeps valid filters and drops malformed ones", () => {
    expect(
      parseAnswerFilters({ engine: "gemini", locale: "de", topic: "pricing", promptId: ID, brandId: "nope", mentioned: "true", cursor: "abc_-1" }),
    ).toEqual({ engine: "gemini", locale: "de", topic: "pricing", promptId: ID, mentioned: true, cursor: "abc_-1" });
    expect(parseAnswerFilters({ engine: "perplexity", mentioned: "yes", cursor: "a b" })).toEqual({});
    expect(parseAnswerFilters({ mentioned: "false" })).toEqual({ mentioned: false });
  });

  it("builds drill-down links that round-trip", () => {
    const href = answersHref("/projects/p1", { engine: "openai", mentioned: true, brandId: ID });
    expect(href).toBe(`/projects/p1/answers?engine=openai&mentioned=true&brandId=${ID}`);
    expect(parseAnswerFilters(Object.fromEntries(new URL(href, "https://x").searchParams))).toEqual({
      engine: "openai",
      mentioned: true,
      brandId: ID,
    });
    expect(answersHref("/projects/p1", {})).toBe("/projects/p1/answers");
  });
});

describe("mention highlighting (REQ-17, REQ-19)", () => {
  it("marks every occurrence, case-insensitively, with the brand label and kind", () => {
    const segments = highlight("Ride Flumserberg is great. Try ride flumserberg or Snowboard Heroes.", [
      { brandName: "Ride Flumserberg", brandKind: "own", extractedName: "Ride Flumserberg" },
      { brandName: "Snowboard Heroes", brandKind: "competitor", extractedName: "Snowboard Heroes" },
    ]);
    expect(segments).toEqual([
      { text: "Ride Flumserberg", mark: { label: "Ride Flumserberg", kind: "own" } },
      { text: " is great. Try " },
      { text: "ride flumserberg", mark: { label: "Ride Flumserberg", kind: "own" } },
      { text: " or " },
      { text: "Snowboard Heroes", mark: { label: "Snowboard Heroes", kind: "competitor" } },
      { text: "." },
    ]);
  });

  it("prefers the longer match and treats unresolved brands as untracked", () => {
    const segments = highlight("Visit Ride Flumserberg School", [
      { brandKind: "own", brandName: "Ride", extractedName: "Ride" },
      { extractedName: "Ride Flumserberg School" },
    ]);
    expect(segments).toEqual([
      { text: "Visit " },
      { text: "Ride Flumserberg School", mark: { label: "Ride Flumserberg School", kind: "untracked" } },
    ]);
  });

  it("returns the text unchanged without mentions", () => {
    expect(highlight("No brands here", [])).toEqual([{ text: "No brands here" }]);
    expect(highlight("", [])).toEqual([]);
  });
});
