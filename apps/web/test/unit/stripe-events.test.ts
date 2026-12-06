import { describe, expect, it } from "vitest";
import type Stripe from "stripe";

import { HANDLED, subscriptionIdOf } from "@/lib/stripe-events";

const event = (type: string, object: object) => ({ type, data: { object } }) as unknown as Stripe.Event;

describe("stripe webhook events", () => {
  it("finds the subscription on subscription, checkout and invoice events", () => {
    expect(subscriptionIdOf(event("customer.subscription.updated", { id: "sub_1" }))).toBe("sub_1");
    expect(subscriptionIdOf(event("checkout.session.completed", { subscription: "sub_2" }))).toBe("sub_2");
    expect(subscriptionIdOf(event("invoice.paid", { parent: { subscription_details: { subscription: "sub_3" } } }))).toBe("sub_3");
    expect(subscriptionIdOf(event("invoice.payment_failed", { subscription: "sub_4" }))).toBe("sub_4");
    expect(subscriptionIdOf(event("checkout.session.completed", { subscription: null }))).toBeNull();
  });

  it("handles only subscription-changing events", () => {
    expect(HANDLED.has("customer.subscription.deleted")).toBe(true);
    expect(HANDLED.has("charge.succeeded")).toBe(false);
  });
});
