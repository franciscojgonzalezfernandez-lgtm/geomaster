import { describe, expect, it } from "vitest";

import { stripeKeyProblem } from "@/lib/stripe-key";

describe("stripe key guard (billing REQ-27)", () => {
  it("accepts only live keys in production", () => {
    expect(stripeKeyProblem("rk_live_x", "production")).toBeNull();
    expect(stripeKeyProblem("sk_live_x", "production")).toBeNull();
    expect(stripeKeyProblem("sk_test_x", "production")).toContain("live-mode");
  });

  it("accepts only test keys locally and in previews", () => {
    for (const env of [undefined, "development", "preview"]) {
      expect(stripeKeyProblem("sk_test_x", env)).toBeNull();
      expect(stripeKeyProblem("rk_live_x", env)).toContain("test-mode");
    }
  });

  it("reports a missing key and never repeats the key itself", () => {
    expect(stripeKeyProblem("", "production")).toContain("not set");
    expect(stripeKeyProblem("sk_live_abc123", "preview")).not.toContain("abc123");
  });
});
