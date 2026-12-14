import { describe, expect, it } from "vitest";

import { nextHeaderScroll } from "@/lib/header-scroll";

const MAX = 2000;

describe("nextHeaderScroll", () => {
  it("hides going down and returns going up", () => {
    const down = nextHeaderScroll({ y: 100, hidden: false }, 300, MAX);
    expect(down).toEqual({ y: 300, hidden: true });
    expect(nextHeaderScroll(down, 250, MAX)).toEqual({ y: 250, hidden: false });
  });

  it("always shows near the top", () => {
    expect(nextHeaderScroll({ y: 0, hidden: false }, 60, MAX).hidden).toBe(false);
  });

  it("ignores jitter but adds up slow scrolling", () => {
    const start = { y: 500, hidden: false };
    const small = nextHeaderScroll(start, 505, MAX);
    expect(small).toEqual(start);
    expect(nextHeaderScroll(small, 510, MAX).hidden).toBe(true);
  });

  it("stays hidden through the bounce at the bottom", () => {
    const bottom = nextHeaderScroll({ y: 1900, hidden: true }, 2060, MAX);
    expect(bottom).toEqual({ y: MAX, hidden: true });
    expect(nextHeaderScroll(bottom, 2010, MAX).hidden).toBe(true);
  });
});
