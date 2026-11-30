import { describe, expect, it } from "vitest";

import { MAX_BLIPS_PER_ENGINE, radarBlips, sectorStart } from "@/lib/radar";

const engines = [
  { label: "ChatGPT", done: 10, total: 24, failed: 2 },
  { label: "Gemini", done: 0, total: 24, failed: 0 },
  { label: "Claude", done: 24, total: 24, failed: 0 },
];

describe("radarBlips (specs/web-design T5)", () => {
  it("draws one blip per finished answer, failures last", () => {
    const blips = radarBlips(engines);
    expect(blips).toHaveLength(36);
    expect(blips.filter((b) => b.failed)).toHaveLength(2);
  });

  it("keeps every blip inside its engine's sector and ring band", () => {
    const blips = radarBlips(engines);
    const first = blips.slice(0, 12);
    const third = blips.slice(12);
    for (const b of first) expect(b.angle).toBeGreaterThan(sectorStart(0, 3));
    for (const b of first) expect(b.angle).toBeLessThan(sectorStart(1, 3));
    for (const b of third) expect(b.angle).toBeGreaterThan(sectorStart(2, 3));
    for (const b of blips) expect(b.r).toBeGreaterThanOrEqual(0);
    for (const b of blips) expect(b.r).toBeLessThan(1);
  });

  it("is stable when more answers arrive", () => {
    const before = radarBlips([{ label: "A", done: 5, total: 20, failed: 0 }]);
    const after = radarBlips([{ label: "A", done: 9, total: 20, failed: 0 }]);
    expect(after.slice(0, 5)).toEqual(before);
  });

  it("caps blips per engine on large scans", () => {
    const blips = radarBlips([{ label: "A", done: 300, total: 300, failed: 0 }]);
    expect(blips).toHaveLength(MAX_BLIPS_PER_ENGINE);
  });
});
