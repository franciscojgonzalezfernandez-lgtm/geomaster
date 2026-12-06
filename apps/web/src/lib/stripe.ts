import "server-only";

import { billing, lookupKey, type BillingInterval, type Currency, type PaidPlanId } from "@geomaster/plans";
import Stripe from "stripe";

let client: Stripe | null = null;

/** Server-only Stripe client (REQ-23). Test or live mode is decided by the key alone. */
export function stripe(): Stripe {
  if (!client) {
    const key = process.env.STRIPE_SECRET_KEY;
    if (!key) throw new Error("STRIPE_SECRET_KEY is not set");
    client = new Stripe(key, { appInfo: { name: "GEOMASTER", url: "https://geo-masterizer.com" } });
  }
  return client;
}

export function billingEnabled(): boolean {
  return Boolean(process.env.STRIPE_SECRET_KEY);
}

/** Stripe price for a plan, interval and currency, found by lookup key (price ids never live in the repo). */
export async function priceFor(planId: PaidPlanId, currency: Currency, interval: BillingInterval): Promise<Stripe.Price> {
  const key = lookupKey(planId, currency, interval);
  const { data } = await stripe().prices.list({ lookup_keys: [key], active: true, limit: 1 });
  if (!data[0]) throw new Error(`No active Stripe price with lookup key ${key}; run scripts/stripe-catalog.sh`);
  return data[0];
}

/** The early-bird coupon while it still has redemptions left (REQ-10), else `null`. */
export async function openEarlyBirdCoupon(): Promise<string | null> {
  if (!billing.earlyBird.open) return null;
  try {
    const coupon = await stripe().coupons.retrieve(billing.earlyBird.couponId);
    const left = coupon.max_redemptions === null || coupon.times_redeemed < coupon.max_redemptions;
    return coupon.valid && left ? coupon.id : null;
  } catch {
    return null;
  }
}

/** Subscription statuses that still hold a plan (REQ-15); a second checkout goes to the portal instead (REQ-11). */
export const LIVE_STATUSES = new Set(["active", "trialing", "past_due"]);

/** Stripe Checkout locales for our interface languages. */
export const CHECKOUT_LOCALE = { en: "en", de: "de", fr: "fr", es: "es" } as const;
