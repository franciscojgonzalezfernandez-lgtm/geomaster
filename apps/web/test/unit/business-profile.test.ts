import { describe, expect, it } from "vitest";

import { profileProblem, profileValues } from "@/lib/business-profile";

describe("business profile form (onboarding-agent T11)", () => {
  it("maps core's field to the field with the error", () => {
    expect(profileProblem({ status: 422, field: "offering" })).toBe("offering");
    expect(profileProblem({ properties: { field: "brand" } })).toBe("brand");
  });

  it("falls back to a generic error", () => {
    expect(profileProblem(undefined)).toBe("generic");
    expect(profileProblem({ field: "projectId" })).toBe("generic");
  });

  it("trims values and fills missing ones with empty text", () => {
    expect(profileValues({ brand: " Ride ", category: "School" })).toEqual({ brand: "Ride", category: "School", offering: "", location: "" });
    expect(profileValues(null)).toEqual({ brand: "", category: "", offering: "", location: "" });
  });
});
