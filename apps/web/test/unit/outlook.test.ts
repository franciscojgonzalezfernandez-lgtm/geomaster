import { describe, expect, it } from "vitest";

import { ensembleTraces, outlookMax, outlookSlots, outlookTicks, projectionFan, type OutlookPoint } from "@/lib/outlook";

const points: OutlookPoint[] = [
  { label: "W45", value: 26, low: 19, high: 33 },
  { label: "W46", value: 29, low: 22, high: 36 },
  { label: "W47", value: 32, low: 26, high: 38 },
];

describe("outlook (specs/web-design T6)", () => {
  it("leaves headroom above the highest interval and projection, capped at 100", () => {
    expect(outlookMax(points)).toBe(50);
    expect(outlookMax(points, { steps: 4, low: 35, high: 41 })).toBe(50);
    expect(outlookMax([{ label: "x", value: 90, low: 85, high: 97 }])).toBe(100);
  });

  it("ticks from 0 to max", () => {
    expect(outlookTicks(50)).toEqual([0, 10, 20, 30, 40, 50]);
    expect(outlookTicks(100)).toEqual([0, 20, 40, 60, 80, 100]);
  });

  it("counts projected slots", () => {
    expect(outlookSlots(points)).toBe(2);
    expect(outlookSlots(points, { steps: 4, low: 35, high: 41 })).toBe(6);
  });

  it("keeps every ensemble trace inside the 95% band and is deterministic", () => {
    const traces = ensembleTraces(points);
    expect(traces).toEqual(ensembleTraces(points));
    for (const trace of traces) {
      trace.forEach((v, i) => {
        expect(v).toBeGreaterThanOrEqual(points[i].low);
        expect(v).toBeLessThanOrEqual(points[i].high);
      });
    }
  });

  it("fans out from the last estimate to the projected range", () => {
    const fan = projectionFan(points, { steps: 4, low: 35, high: 41 });
    expect(fan[0]).toEqual([2, 32, 32]);
    expect(fan[4]).toEqual([6, 35, 41]);
  });
});
