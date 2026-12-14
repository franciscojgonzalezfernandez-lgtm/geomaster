import { getPlan, isPaidPlanId, monthlyPrice, type PaidPlanId, type Plan, type PlanId } from "@geomaster/plans";

/** Everything a plan sets, in display order. Keys match `Pricing.row.*`. */
export const PLAN_FEATURES = [
  "domains",
  "prompts",
  "engines",
  "languages",
  "scans",
  "competitors",
  "history",
  "recommendations",
  "verification",
  "artifacts",
  "seats",
  "consulting",
] as const;
export type PlanFeature = (typeof PLAN_FEATURES)[number];

/** In plans.json but not in the product yet: shown as "coming soon", never as something a customer loses. */
export const NOT_SHIPPED: ReadonlySet<PlanFeature> = new Set<PlanFeature>(["artifacts", "seats"]);

/** Languages and engines in the order core keeps them when a plan allows fewer (ScanPlanner). */
const LOCALE_ORDER = ["en", "de", "fr", "es"] as const;
const ENGINE_ORDER = ["openai", "gemini", "claude"] as const;
export type MeasuredLocale = (typeof LOCALE_ORDER)[number];
export type EngineId = (typeof ENGINE_ORDER)[number];

/** A comparable size for each feature; "no limit" is the largest. */
export function featureSize(plan: Plan, feature: PlanFeature): number {
  const size = (n: number | null) => n ?? Number.POSITIVE_INFINITY;
  switch (feature) {
    case "domains":
      return size(plan.domains);
    case "prompts":
      return size(plan.prompts);
    case "engines":
      return plan.engines;
    case "languages":
      return plan.languages;
    case "scans":
      return plan.scanFrequency === "weekly" ? 1 : 0;
    case "competitors":
      return size(plan.competitorsPerDomain);
    case "history":
      return size(plan.historyMonths);
    case "recommendations":
      return size(plan.recommendationsVisible);
    case "verification":
      return plan.recommendationVerification ? 1 : 0;
    case "artifacts":
      return size(plan.artifactsPerMonth);
    case "seats":
      return size(plan.seats);
    case "consulting":
      return size(plan.consultingMinutesPerMonth);
  }
}

/** What `to` has less of than `from` (shipped features only). Swap the arguments for what an upgrade adds. */
export function lostFeatures(from: PlanId, to: PlanId): PlanFeature[] {
  const [a, b] = [getPlan(from), getPlan(to)];
  return PLAN_FEATURES.filter((f) => !NOT_SHIPPED.has(f) && featureSize(b, f) < featureSize(a, f));
}

export type SwitchTarget = "free" | PaidPlanId;

export function isSwitchTarget(value: unknown): value is SwitchTarget {
  return typeof value === "string" && (value === "free" || isPaidPlanId(value));
}

const price = (id: PlanId) => (isPaidPlanId(id) ? monthlyPrice(id) : 0);

export function isDowngrade(from: PlanId, to: PlanId): boolean {
  return price(to) < price(from);
}

/** The paid plan to offer someone who is about to cancel: one step below theirs, if there is one. */
export function smallerPaidPlan(from: PlanId): PaidPlanId | null {
  const paid = (["starter", "pro", "premium"] as const).filter((id) => isDowngrade(from, id));
  return paid.at(-1) ?? null;
}

/** What the account has now, next to which a limit means something. */
export interface PlanUsage {
  projects: number;
  /** Prompts of the whole account, as the plan limit counts them. */
  prompts: number;
  answers: number;
  /** Largest project: scans and lists apply these limits per project. */
  maxPrompts: number;
  maxCompetitors: number;
  maxOpenRecommendations: number;
  /** Measurement languages of each project that is not archived. */
  languages: MeasuredLocale[][];
}

/** Languages that stop being measured in at least one project, as core picks them. */
export function droppedLanguages(usage: PlanUsage, to: PlanId): MeasuredLocale[] {
  const allowed = getPlan(to).languages;
  const dropped = new Set(usage.languages.flatMap((project) => LOCALE_ORDER.filter((l) => project.includes(l)).slice(allowed)));
  return LOCALE_ORDER.filter((l) => dropped.has(l));
}

export function droppedEngines(from: PlanId, to: PlanId): EngineId[] {
  return ENGINE_ORDER.slice(getPlan(to).engines, getPlan(from).engines);
}

/** How much of a limit is in use, for the features that fill up. */
export function usedOf(feature: PlanFeature, usage: PlanUsage): number | null {
  switch (feature) {
    case "domains":
      return usage.projects;
    case "prompts":
      return usage.prompts;
    case "languages":
      return Math.max(0, ...usage.languages.map((l) => l.length));
    case "competitors":
      return usage.maxCompetitors;
    default:
      return null;
  }
}

/** Whether the account already uses more than `to` allows, so the change is felt right away. */
export function exceeds(feature: PlanFeature, usage: PlanUsage, to: PlanId): number | null {
  const used = feature === "prompts" ? usage.maxPrompts : feature === "recommendations" ? usage.maxOpenRecommendations : usedOf(feature, usage);
  return used !== null && used > featureSize(getPlan(to), feature) ? used : null;
}

/**
 * Whether a loss changes something the account has today, rather than only lowering a ceiling it does
 * not reach. A feature that goes away altogether always does. These come first on the downgrade page (specs/billing REQ-34).
 */
export function affectsNow(feature: PlanFeature, usage: PlanUsage, to: PlanId): boolean {
  switch (feature) {
    case "engines":
    case "scans":
    case "verification":
    case "consulting":
      return true;
    case "languages":
      return droppedLanguages(usage, to).length > 0;
    case "history":
      return getPlan(to).historyMonths === 0;
    default:
      return exceeds(feature, usage, to) !== null;
  }
}

export function measuredLanguages(usage: PlanUsage): MeasuredLocale[] {
  const used = new Set(usage.languages.flat());
  return LOCALE_ORDER.filter((l) => used.has(l));
}

export function planEngines(plan: PlanId): EngineId[] {
  return ENGINE_ORDER.slice(0, getPlan(plan).engines);
}
