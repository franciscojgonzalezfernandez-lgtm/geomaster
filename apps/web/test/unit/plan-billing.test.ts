import {
  annualMonthsFree,
  earlyBirdPrice,
  lookupKey,
  monthlyPrice,
  paidPlans,
  parseLookupKey,
  priceFor,
} from "@geomaster/plans";
import { describe, expect, it } from "vitest";

describe("plan billing helpers", () => {
  it("lists the three self-serve paid plans in order", () => {
    expect(paidPlans().map((p) => p.id)).toEqual(["starter", "pro", "premium"]);
  });

  it("takes the CHF price from the plan", () => {
    expect(monthlyPrice("pro")).toBe(169);
  });

  it("charges ten months for a year (two months free)", () => {
    expect(priceFor("starter", "year")).toBe(590);
    expect(priceFor("starter", "month")).toBe(59);
    expect(annualMonthsFree()).toBe(2);
  });

  it("applies the early-bird discount", () => {
    expect(earlyBirdPrice("starter", "month")).toBe(35.4);
    expect(earlyBirdPrice("premium", "year")).toBe(4140);
  });

  it("round-trips Stripe lookup keys", () => {
    const key = lookupKey("premium", "year");
    expect(key).toBe("geomaster_premium_chf_year");
    expect(parseLookupKey(key)).toEqual({ planId: "premium", interval: "year" });
    expect(parseLookupKey("geomaster_pro_eur_month")).toBeNull();
  });
});
