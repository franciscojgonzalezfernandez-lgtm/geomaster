import { describe, expect, it } from "vitest";

import { outlookSeries, windowNotes } from "@/lib/overview";

const label = (at: string) => at.slice(5, 10);
const describeChanges = (changes: { kind?: string; to?: string }[]) => changes.map((c) => `${c.kind}:${c.to}`).join(",");

const point = (day: string, value?: number) => ({
  finishedAt: `2026-11-${day}T10:00:00Z`,
  value,
  low: value == null ? undefined : value - 5,
  high: value == null ? undefined : value + 5,
  n: 60,
  sufficient: value != null,
});

describe("overview mapping (dashboard T2)", () => {
  it("labels points and keeps markers on their scan", () => {
    const s = outlookSeries(
      {
        points: [point("01", 20), point("08", 24), point("15", 30)],
        markers: [{ at: 2, changes: [{ kind: "formula", from: "geo-1-noT", to: "geo-1" }] }],
      },
      label,
      describeChanges,
    );
    expect(s.points).toEqual([
      { label: "11-01", value: 20, low: 15, high: 25 },
      { label: "11-08", value: 24, low: 19, high: 29 },
      { label: "11-15", value: 30, low: 25, high: 35 },
    ]);
    expect(s.markers).toEqual([{ at: 2, label: "formula:geo-1" }]);
    expect(s.projection).toBeUndefined();
  });

  it("drops insufficient points and moves their markers to the next kept point", () => {
    const s = outlookSeries(
      {
        points: [point("01", 20), point("08"), point("15", 30), point("22")],
        markers: [
          { at: 1, changes: [{ kind: "extractor", to: "ext-3" }] },
          { at: 2, changes: [{ kind: "model", to: "m-2" }] },
          { at: 3, changes: [{ kind: "resolver", to: "r-2" }] },
        ],
      },
      label,
      describeChanges,
    );
    expect(s.points.map((p) => p.label)).toEqual(["11-01", "11-15"]);
    expect(s.markers).toEqual([{ at: 1, label: "extractor:ext-3; model:m-2" }]);
  });

  it("passes the projection through only when it is complete", () => {
    const history = { points: [point("01", 20), point("08", 24)] };
    expect(outlookSeries({ ...history, projection: { steps: 4, low: 26, high: 34 } }, label, describeChanges).projection).toEqual({
      steps: 4,
      low: 26,
      high: 34,
    });
    expect(outlookSeries({ ...history, projection: { steps: 4 } }, label, describeChanges).projection).toBeUndefined();
  });

  it("counts partial scans and answers without data in the window", () => {
    expect(
      windowNotes({
        window: [{ status: "completed" }, { status: "partial" }, { status: "partial" }],
        answersWithoutData: 7,
      }),
    ).toEqual({ partialScans: 2, withoutData: 7 });
    expect(windowNotes({})).toEqual({ partialScans: 0, withoutData: 0 });
  });
});
