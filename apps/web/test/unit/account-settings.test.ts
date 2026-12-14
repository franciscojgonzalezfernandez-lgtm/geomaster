import { describe, expect, it } from "vitest";

import { confirmsDeletion, deletionError, exportFileName, willRenew } from "@/lib/account-settings";

describe("account settings (accounts-projects REQ-18, REQ-20)", () => {
  it("only accepts the user's own email as confirmation", () => {
    expect(confirmsDeletion(" Ana@Example.ch ", "ana@example.ch")).toBe(true);
    for (const typed of ["", "ana@example.com", null, undefined]) expect(confirmsDeletion(typed, "ana@example.ch")).toBe(false);
  });

  it("tells a renewing subscription from other failures", () => {
    expect(deletionError(409)).toBe("subscription");
    expect(deletionError(503)).toBe("failed");
  });

  it("only blocks on a subscription that would charge again", () => {
    expect(willRenew({ status: "active" })).toBe(true);
    expect(willRenew({ status: "past_due", cancelAtPeriodEnd: false })).toBe(true);
    expect(willRenew({ status: "active", cancelAtPeriodEnd: true })).toBe(false);
    expect(willRenew({ status: "canceled" })).toBe(false);
    expect(willRenew(undefined)).toBe(false);
  });

  it("dates the export file", () => {
    expect(exportFileName(new Date("2026-12-14T10:00:00Z"))).toBe("geomaster-export-2026-12-14.json");
  });
});
