import data from "../plans.json";

export type PlanId = "free" | "starter" | "beta" | "pro" | "premium" | "enterprise";

/** `null` means "custom / unlimited" (enterprise or no cap). */
export interface Plan {
  id: PlanId;
  selfServe: boolean;
  priceChfMonthly: number | null;
  domains: number | null;
  prompts: number | null;
  engines: number;
  languages: number;
  scanFrequency: "once" | "weekly";
  /** Prompts per account measured a second time each week (scan-engine REQ-24); 0 = none. */
  keyPrompts: number | null;
  competitorsPerDomain: number | null;
  artifactsPerMonth: number | null;
  seats: number | null;
  historyMonths: number | null;
  consultingMinutesPerMonth: number | null;
  /** Open recommendations shown per project (recommendations REQ-17). */
  recommendationsVisible: number | null;
  /** Whether "done" recommendations are verified by the next scans (recommendations REQ-17). */
  recommendationVerification: boolean;
}

export const plans = data.plans as Plan[];

export function getPlan(id: PlanId): Plan {
  const plan = plans.find((p) => p.id === id);
  if (!plan) throw new Error(`Unknown plan: ${id}`);
  return plan;
}

export type BillingInterval = "month" | "year";
export type PaidPlanId = "starter" | "pro" | "premium";

export interface EarlyBird {
  couponId: string;
  percentOff: number;
  durationMonths: number;
  maxRedemptions: number;
  promotionCode: string;
  /** Closed by hand once the 20 redemptions are gone, so the page stops advertising it. */
  open: boolean;
}

export interface Billing {
  annualMonthsCharged: number;
  earlyBird: EarlyBird;
  consultingBookingUrl: string | null;
}

export const billing = data.billing as Billing;

const PAID_PLAN_IDS: readonly PaidPlanId[] = ["starter", "pro", "premium"];

/** Self-serve plans that are bought through Stripe, in display order. */
export function paidPlans(): Plan[] {
  return plans.filter((p): p is Plan & { id: PaidPlanId } => isPaidPlanId(p.id) && p.selfServe);
}

export function isPaidPlanId(id: string): id is PaidPlanId {
  return (PAID_PLAN_IDS as readonly string[]).includes(id);
}

/** Monthly list price of a paid plan in CHF, the only currency prices are set in (REQ-3). */
export function monthlyPrice(planId: PaidPlanId): number {
  const chf = getPlan(planId).priceChfMonthly;
  if (chf === null) throw new Error(`Plan ${planId} has no CHF price`);
  return chf;
}

/** CHF price per billing interval: annual is monthly x annualMonthsCharged (2 months free). */
export function priceFor(planId: PaidPlanId, interval: BillingInterval): number {
  const monthly = monthlyPrice(planId);
  return interval === "year" ? monthly * billing.annualMonthsCharged : monthly;
}

/** Months saved by paying yearly. */
export function annualMonthsFree(): number {
  return 12 - billing.annualMonthsCharged;
}

/** Price per interval while the early-bird coupon applies, rounded to cents. */
export function earlyBirdPrice(planId: PaidPlanId, interval: BillingInterval): number {
  const full = priceFor(planId, interval);
  return Math.round(full * (100 - billing.earlyBird.percentOff)) / 100;
}

/** Stripe price lookup key, e.g. `geomaster_pro_chf_year`. Price ids never live in the repo. */
export function lookupKey(planId: PaidPlanId, interval: BillingInterval): string {
  return `geomaster_${planId}_chf_${interval}`;
}

/** Inverse of {@link lookupKey}; `null` for keys that are not ours. */
export function parseLookupKey(key: string): { planId: PaidPlanId; interval: BillingInterval } | null {
  const match = /^geomaster_(starter|pro|premium)_chf_(month|year)$/.exec(key);
  return match ? { planId: match[1] as PaidPlanId, interval: match[2] as BillingInterval } : null;
}
