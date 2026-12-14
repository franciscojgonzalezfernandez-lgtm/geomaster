import "server-only";

import { billing, lookupKey, parseLookupKey, type BillingInterval, type PaidPlanId } from "@geomaster/plans";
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

/** Stripe price (CHF) for a plan and interval, found by lookup key (price ids never live in the repo). */
export async function priceFor(planId: PaidPlanId, interval: BillingInterval): Promise<Stripe.Price> {
  const key = lookupKey(planId, interval);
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

/**
 * A portal page that confirms one plan change (specs/billing REQ-33): the new price, or cancellation
 * for `free`. Stripe applies cheaper plans and cancellations at the end of the paid period. If Stripe
 * will not open that page (for example, a change is already scheduled), the portal's home page opens.
 */
export async function planChangeUrl(
  subscription: { customer: string; id: string },
  change: { to: "free" | PaidPlanId; interval: BillingInterval },
  locale: keyof typeof CHECKOUT_LOCALE,
  returnUrl: string,
  doneUrl: string,
): Promise<string> {
  try {
    const flow = { after_completion: { type: "redirect" as const, redirect: { return_url: doneUrl } } };
    const base = {
      customer: subscription.customer,
      locale: CHECKOUT_LOCALE[locale],
      return_url: returnUrl,
      configuration: await portalConfigurationId(),
    };
    if (change.to === "free") {
      const session = await stripe().billingPortal.sessions.create({
        ...base,
        flow_data: { ...flow, type: "subscription_cancel", subscription_cancel: { subscription: subscription.id } },
      });
      return session.url;
    }
    const [price, current] = await Promise.all([priceFor(change.to, change.interval), stripe().subscriptions.retrieve(subscription.id)]);
    const item = current.items.data[0];
    if (!item) throw new Error("subscription without items");
    const session = await stripe().billingPortal.sessions.create({
      ...base,
      flow_data: {
        ...flow,
        type: "subscription_update_confirm",
        subscription_update_confirm: { subscription: subscription.id, items: [{ id: item.id, price: price.id, quantity: 1 }] },
      },
    });
    return session.url;
  } catch (e) {
    console.error(`stripe: no plan change page, opening the portal instead: ${e instanceof Error ? e.message : e}`);
    return portalUrl(subscription.customer, locale, returnUrl);
  }
}

/** The smaller plan a subscription already moves to at the end of the period, if the owner chose one (REQ-35). */
export async function scheduledPlan(subscriptionId: string): Promise<PaidPlanId | null> {
  try {
    const { schedule } = await stripe().subscriptions.retrieve(subscriptionId, { expand: ["schedule.phases.items.price"] });
    if (!schedule || typeof schedule === "string") return null;
    const next = schedule.phases.find((phase) => phase.start_date * 1000 > Date.now());
    const price = next?.items[0]?.price;
    const key = price && typeof price === "object" && "lookup_key" in price ? price.lookup_key : null;
    return key ? (parseLookupKey(key)?.planId ?? null) : null;
  } catch (e) {
    console.error(`stripe: scheduled plan not read: ${e instanceof Error ? e.message : e}`);
    return null;
  }
}
