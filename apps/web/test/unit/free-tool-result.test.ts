import { describe, expect, it } from "vitest";

import { failureKind, isCheckId, progress, sources, verdict } from "@/lib/free-tool/result";

describe("free-check result (free-tool T6)", () => {
  it("only looks up well-formed ids", () => {
    expect(isCheckId("f5e4a804-4a58-4298-970a-de96a417413e")).toBe(true);
    expect(isCheckId("../projects")).toBe(false);
  });

  it("moves to the engine once there is a question (REQ-8)", () => {
    expect(progress({ question: null }).map((s) => s.state)).toEqual(["now", "next", "next"]);
    expect(progress({ question: "Best school?" }).map((s) => s.state)).toEqual(["done", "now", "next"]);
  });

  it("says whether and where the brand is named (REQ-6)", () => {
    const brands = [
      { name: "Rival", position: 1, own: false },
      { name: "Ride Flumserberg", position: 2, own: true },
    ];
    expect(verdict({ brand: "Ride", domain: "ride.ch", brands })).toEqual({ brand: "Ride", position: 2, total: 2 });
    expect(verdict({ brand: null, domain: "ride.ch", brands: brands.slice(0, 1) })).toEqual({ brand: "ride.ch", position: null, total: 1 });
  });

  it("groups core's failure reasons", () => {
    expect(["unknown_business", "question_failed", "engine_failed", "timeout", "extraction_failed", null].map(failureKind)).toEqual(["site", "site", "engine", "timeout", "internal", "internal"]);
  });

  it("links each cited page once and never a script address", () => {
    const c = (url: string, title: string | null = null) => ({ url, title, domain: "a.ch" });
    const list = sources({ answer: { text: "", searchSuggestionsHtml: null, citations: [c("https://a.ch/1", "One"), c("https://a.ch/1"), c("javascript:alert(1)"), c("https://a.ch/2")] } });
    expect(list.map((s) => s.label)).toEqual(["One", "a.ch"]);
  });
});
