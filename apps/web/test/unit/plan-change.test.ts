import { describe, expect, it } from "vitest";

import { affectsNow, droppedEngines, droppedLanguages, exceeds, isDowngrade, isSwitchTarget, lostFeatures, smallerPaidPlan, usedOf, type PlanUsage } from "@/lib/plan-change";

const usage: PlanUsage = {
  projects: 3,
  prompts: 120,
  answers: 900,
  maxPrompts: 60,
  maxCompetitors: 4,
  maxOpenRecommendations: 12,
  languages: [["fr", "de", "en"], ["es"], []],
};

describe("plan changes (specs/billing REQ-32..34)", () => {
  it("lists everything a smaller plan has less of, and nothing that is equal", () => {
    expect(lostFeatures("pro", "starter")).toEqual(["domains", "prompts", "languages", "competitors", "history", "recommendations"]);
    expect(lostFeatures("starter", "free")).toEqual(["prompts", "engines", "languages", "scans", "competitors", "history", "recommendations", "verification"]);
    expect(lostFeatures("premium", "pro")).toContain("consulting");
    expect(lostFeatures("starter", "pro")).toEqual([]);
  });

  it("never says a customer loses something the product does not have yet", () => {
    expect(lostFeatures("premium", "free")).not.toContain("artifacts");
    expect(lostFeatures("premium", "free")).not.toContain("seats");
  });

  it("knows up from down, also for the free and beta plans", () => {
    expect(isDowngrade("pro", "starter")).toBe(true);
    expect(isDowngrade("starter", "free")).toBe(true);
    expect(isDowngrade("starter", "pro")).toBe(false);
    expect(isDowngrade("pro", "pro")).toBe(false);
    expect(isDowngrade("beta", "starter")).toBe(false);
  });

  it("only switches to plans sold through Stripe, or to free", () => {
    expect(["free", "starter", "pro", "premium"].every(isSwitchTarget)).toBe(true);
    expect([null, "", "beta", "enterprise", "x"].some(isSwitchTarget)).toBe(false);
  });

  it("offers the next smaller paid plan to someone who is cancelling", () => {
    expect(smallerPaidPlan("premium")).toBe("pro");
    expect(smallerPaidPlan("pro")).toBe("starter");
    expect(smallerPaidPlan("starter")).toBeNull();
  });

  it("drops languages and engines in the order core keeps them", () => {
    expect(droppedLanguages(usage, "starter")).toEqual(["fr"]);
    expect(droppedLanguages(usage, "free")).toEqual(["de", "fr"]);
    expect(droppedLanguages(usage, "pro")).toEqual([]);
    expect(droppedEngines("pro", "free")).toEqual(["gemini", "claude"]);
    expect(droppedEngines("pro", "starter")).toEqual([]);
  });

  it("separates what changes today from limits the account does not reach", () => {
    expect(affectsNow("domains", usage, "starter")).toBe(true);
    expect(affectsNow("competitors", usage, "starter")).toBe(false);
    expect(affectsNow("history", usage, "starter")).toBe(false);
    expect(affectsNow("history", usage, "free")).toBe(true);
    expect(affectsNow("languages", { ...usage, languages: [["en"]] }, "free")).toBe(false);
  });

  it("compares usage with the new limit", () => {
    expect(exceeds("domains", usage, "starter")).toBe(3);
    expect(exceeds("prompts", usage, "starter")).toBe(60);
    expect(exceeds("competitors", usage, "starter")).toBeNull();
    expect(exceeds("recommendations", usage, "starter")).toBe(12);
    expect(exceeds("history", usage, "free")).toBeNull();
    expect(usedOf("prompts", usage)).toBe(120);
    expect(usedOf("languages", { ...usage, languages: [] })).toBe(0);
  });
});
