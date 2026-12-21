import { describe, expect, it } from "vitest";

import { adjacentMonths, isOpsEmail, opsMonth } from "@/lib/ops";
import { serviceTokenClaims } from "@/lib/token-claims";

describe("operator backoffice (budget-guard-backoffice T3)", () => {
  it("accepts only listed emails, case-insensitively", () => {
    const list = " Javi@Example.com, ops@example.com ,";
    expect(isOpsEmail("javi@example.com", list)).toBe(true);
    expect(isOpsEmail("OPS@example.com", list)).toBe(true);
    expect(isOpsEmail("other@example.com", list)).toBe(false);
    expect(isOpsEmail("", list)).toBe(false);
    expect(isOpsEmail("javi@example.com", undefined)).toBe(false);
    expect(isOpsEmail("javi@example.com", "")).toBe(false);
  });

  it("reads YYYY-MM months only", () => {
    expect(opsMonth("2026-12")).toBe("2026-12");
    expect(opsMonth("2026-13")).toBeUndefined();
    expect(opsMonth(["2026-12"])).toBeUndefined();
    expect(opsMonth(undefined)).toBeUndefined();
  });

  it("steps across year boundaries", () => {
    expect(adjacentMonths("2027-01")).toEqual({ previous: "2026-12", next: "2027-02" });
    expect(adjacentMonths("2026-12")).toEqual({ previous: "2026-11", next: "2027-01" });
  });

  it("adds the ops scope to an account token only when asked", () => {
    expect(serviceTokenClaims("u", { id: "a", planId: "free" }, 0, true).scope).toBe("ops");
    expect(serviceTokenClaims("u", { id: "a", planId: "free" }, 0)).not.toHaveProperty("scope");
    expect(serviceTokenClaims("u", undefined, 0, true)).not.toHaveProperty("scope");
  });
});
