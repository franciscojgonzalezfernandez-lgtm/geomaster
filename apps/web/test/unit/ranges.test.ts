import { describe, expect, it } from "vitest";

import { dotStates, intervalBox, isSufficient, MIN_ANSWERS, scalePct } from "@/lib/ranges";

describe("ranges helpers (specs/web-design)", () => {
  it("places values on the scale and clamps them", () => {
    expect(scalePct(32)).toBe(32);
    expect(scalePct(4, 8)).toBe(50);
    expect(scalePct(-5)).toBe(0);
    expect(scalePct(140)).toBe(100);
    expect(scalePct(Number.NaN)).toBe(0);
  });

  it("draws an interval box even when low and high are swapped (REQ-6)", () => {
    expect(intervalBox(26, 38)).toEqual({ left: 26, width: 12 });
    expect(intervalBox(38, 26)).toEqual({ left: 26, width: 12 });
    expect(intervalBox(3, 6, 8)).toEqual({ left: 37.5, width: 37.5 });
  });

  it("needs 30 answers before showing a number (REQ-7)", () => {
    expect(MIN_ANSWERS).toBe(30);
    expect(isSufficient(29)).toBe(false);
    expect(isSufficient(30)).toBe(true);
  });

  it("fills hits first and never overflows (REQ-8)", () => {
    const dots = dotStates(96, 25);
    expect(dots).toHaveLength(96);
    expect(dots.filter(Boolean)).toHaveLength(25);
    expect(dots.slice(0, 25).every(Boolean)).toBe(true);
    expect(dotStates(10, 40).filter(Boolean)).toHaveLength(10);
    expect(dotStates(-3, 2)).toEqual([]);
  });
});
