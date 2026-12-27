import { describe, expect, it } from "vitest";

import { scanAvailability } from "@/lib/next-scan";

const now = Date.parse("2026-12-27T10:00:00Z");

describe("when the next scan may start (scan-engine REQ-23)", () => {
  it("is now without scans, or when the only scans failed", () => {
    expect(scanAvailability([], "once", now)).toEqual({ kind: "now" });
    expect(scanAvailability([{ status: "failed", createdAt: "2026-12-27T09:00:00Z" }], "weekly", now)).toEqual({ kind: "now" });
  });

  it("is used up after one scan on a one-scan plan", () => {
    expect(scanAvailability([{ status: "partial", createdAt: "2026-10-01T09:00:00Z" }], "once", now)).toEqual({ kind: "used" });
  });

  it("is seven days after the newest scan on a weekly plan, whatever the list order", () => {
    const scans = [
      { status: "completed", createdAt: "2026-12-10T09:00:00Z" },
      { status: "completed", createdAt: "2026-12-24T09:00:00Z" },
    ];
    expect(scanAvailability(scans, "weekly", now)).toEqual({ kind: "from", date: new Date("2026-12-31T09:00:00Z") });
    expect(scanAvailability(scans, "weekly", Date.parse("2026-12-31T09:00:00Z"))).toEqual({ kind: "now" });
  });

  it("is not moved by a key run, the second measurement of the week (REQ-25)", () => {
    const scans = [
      { status: "completed", scope: "full", createdAt: "2026-12-22T09:00:00Z" },
      { status: "completed", scope: "key", createdAt: "2026-12-25T09:00:00Z" },
    ];
    expect(scanAvailability(scans, "weekly", now)).toEqual({ kind: "from", date: new Date("2026-12-29T09:00:00Z") });
  });
});
