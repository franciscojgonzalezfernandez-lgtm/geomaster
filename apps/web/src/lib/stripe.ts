import "server-only";

import { billing, lookupKey, type BillingInterval, type Currency, type PaidPlanId } from "@geomaster/plans";
import Stripe from "stripe";

import { stripeKeyProblem } from "./stripe-key";

let client: Stripe | null = null;

/** Server-only Stripe client (REQ-23). The key decides test or live mode; REQ-27 ties it to the environment. */
export function stripe(): Stripe {
  if (!client) {
    const problem = stripeKeyProblem(process.env.STRIPE_SECRET_KEY, process.env.VERCEL_ENV);
    if (problem) throw new Error(problem);
    client = new Stripe(process.env.STRIPE_SECRET_KEY!, { appInfo: { name: "GEOMASTER", url: "https://geo-masterizer.com" } });
  }
  return client;
}

export function billingEnabled(): boolean {
  if (!process.env.STRIPE_SECRET_KEY) return false;
  const problem = stripeKeyProblem(process.env.STRIPE_SECRET_KEY, process.env.VERCEL_ENV);
  if (problem) console.error(`stripe: billing is off, ${problem}`);
  return !problem;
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

let portalConfiguration: string | null | undefined;

/** The Customer Portal configuration made by scripts/stripe-catalog.sh (plan switching rules), if any. */
export async function portalConfigurationId(): Promise<string | undefined> {
  if (portalConfiguration === undefined) {
    const { data } = await stripe().billingPortal.configurations.list({ limit: 100, active: true });
    portalConfiguration = data.find((c) => c.metadata?.catalog === "geomaster")?.id ?? null;
  }
  return portalConfiguration ?? undefined;
}

/** A Customer Portal session for an account's Stripe customer (REQ-20), returning to the billing page. */
export async function portalUrl(customer: string, locale: keyof typeof CHECKOUT_LOCALE, returnUrl: string): Promise<string> {
  const session = await stripe().billingPortal.sessions.create({
    customer,
    locale: CHECKOUT_LOCALE[locale],
    return_url: returnUrl,
    configuration: await portalConfigurationId(),
  });
  return session.url;
}
