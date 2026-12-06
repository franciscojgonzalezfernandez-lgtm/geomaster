import {
  annualMonthsFree,
  billing,
  defaultCurrency,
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

  it("prices CHF from the plan and EUR from the billing block", () => {
    expect(monthlyPrice("pro", "CHF")).toBe(169);
    expect(monthlyPrice("pro", "EUR")).toBe(billing.eurMonthly.pro);
  });

  it("charges ten months for a year (two months free)", () => {
    expect(priceFor("starter", "CHF", "year")).toBe(590);
    expect(priceFor("starter", "CHF", "month")).toBe(59);
    expect(annualMonthsFree()).toBe(2);
  });

  it("applies the early-bird discount", () => {
    expect(earlyBirdPrice("starter", "CHF", "month")).toBe(35.4);
    expect(earlyBirdPrice("premium", "EUR", "year")).toBe(4140);
  });

  it("defaults to CHF for Swiss locales and EUR for Spanish", () => {
    expect(defaultCurrency("de")).toBe("CHF");
    expect(defaultCurrency("es")).toBe("EUR");
    expect(defaultCurrency("xx")).toBe("CHF");
  });

  it("round-trips Stripe lookup keys", () => {
    const key = lookupKey("premium", "EUR", "year");
    expect(key).toBe("geomaster_premium_eur_year");
    expect(parseLookupKey(key)).toEqual({ planId: "premium", currency: "EUR", interval: "year" });
    expect(parseLookupKey("other_pro_chf_month")).toBeNull();
  });
});
