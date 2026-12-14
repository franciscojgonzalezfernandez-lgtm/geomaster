import type { Plan } from "@geomaster/plans";
import type { getFormatter, getTranslations } from "next-intl/server";

import type { PlanFeature } from "./plan-change";

type Formatter = Awaited<ReturnType<typeof getFormatter>>;
type PricingText = Awaited<ReturnType<typeof getTranslations<"Pricing">>>;

/** CHF amounts: whole ones without decimals, early-bird ones with cents. */
export function money(format: Formatter, amount: number): string {
  const digits = Number.isInteger(amount) ? 0 : 2;
  return format.number(amount, {
    style: "currency",
    currency: "CHF",
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
}

/** One plan limit as a short value ("100", "Weekly", "12 months"), the same on every page. */
export function planValue(plan: Plan, feature: PlanFeature, t: PricingText, format: Formatter): string {
  const limit = (n: number | null) => (n === null ? t("value.custom") : format.number(n));
  switch (feature) {
    case "domains":
      return limit(plan.domains);
    case "prompts":
      return limit(plan.prompts);
    case "engines":
      return format.number(plan.engines);
    case "languages":
      return format.number(plan.languages);
    case "scans":
      return plan.scanFrequency === "once" ? t("value.once") : t("value.weekly");
    case "competitors":
      return limit(plan.competitorsPerDomain);
    case "history":
      if (plan.historyMonths === 0) return t("value.none");
      return plan.historyMonths === null ? t("value.unlimited") : t("value.months", { count: plan.historyMonths });
    case "recommendations":
      return limit(plan.recommendationsVisible);
    case "verification":
      return plan.recommendationVerification ? t("value.yes") : t("value.no");
    case "artifacts":
      return plan.artifactsPerMonth === 0 ? t("value.none") : limit(plan.artifactsPerMonth);
    case "seats":
      return limit(plan.seats);
    case "consulting":
      if (plan.consultingMinutesPerMonth === 0) return t("value.none");
      return plan.consultingMinutesPerMonth === null ? t("value.custom") : t("value.minutes", { count: plan.consultingMinutesPerMonth });
  }
}
