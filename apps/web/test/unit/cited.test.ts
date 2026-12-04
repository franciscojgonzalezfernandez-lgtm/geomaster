import { describe, expect, it } from "vitest";

import { citedRows, parseClass } from "@/lib/cited";

describe("cited pages mapping (dashboard T9)", () => {
  it("parses the class filter and ignores unknown values", () => {
    expect(parseClass("own")).toBe("own");
    expect(parseClass(["third_party", "own"])).toBe("third_party");
    expect(parseClass("partner")).toBeUndefined();
    expect(parseClass(undefined)).toBeUndefined();
  });

  it("maps domains to bars by share of answers, coloured by class", () => {
    const rows = citedRows(
      [
        { domain: "wiki.ch", domainClass: "third_party", answers: 30 },
        { domain: "heroes.ch", domainClass: "competitor", answers: 12 },
        { domain: "ride-flumserberg.ch", domainClass: "own", answers: 6 },
      ],
      60,
    );
    expect(rows).toEqual([
      { name: "wiki.ch", share: 50, series: "neutral", domainClass: "third_party" },
      { name: "heroes.ch", share: 20, series: "rival-1", domainClass: "competitor" },
      { name: "ride-flumserberg.ch", share: 10, series: "you", domainClass: "own" },
    ]);
  });

  it("returns no bars without answers", () => {
    expect(citedRows([{ domain: "wiki.ch", answers: 0 }], 0)).toEqual([]);
  });
});
