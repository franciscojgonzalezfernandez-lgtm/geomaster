import { getPlan, paidPlans, priceFor, type BillingInterval, type PaidPlanId, type PlanId } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";

import { CoverageDial } from "@/components/plan-art";
import { Badge, STRIPE } from "@/components/ui/badge";
import { Icon, IconTile } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { isDowngrade, lostFeatures, type SwitchTarget } from "@/lib/plan-change";
import { money, planValue } from "@/lib/plan-text";

/**
 * The other plans next to the current one (REQ-32): what each adds, or how much it takes away. Moving
 * up goes to Stripe; moving down goes through the page that lists every loss first (REQ-33).
 */
export async function PlanOptions({
  current,
  interval,
  switchable,
  canBuy,
  locale,
  headless = false,
}: {
  current: PlanId;
  interval: BillingInterval;
  /** Paid through Stripe: switch the subscription. Otherwise plans are bought at checkout. */
  switchable: boolean;
  canBuy: boolean;
  locale: string;
  /** The caller brings its own heading (the upgrade showcase on Overview). */
  headless?: boolean;
}) {
  const [t, tPrice, tPlan, format] = await Promise.all([
    getTranslations("Billing"),
    getTranslations("Pricing"),
    getTranslations("Plans"),
    getFormatter(),
  ]);
  const options = [...(switchable ? (["free"] as const) : []), ...paidPlans().map((p) => p.id as PaidPlanId)].filter((id) => id !== current);

  const action = (id: SwitchTarget, down: boolean) => {
    if (switchable && down) {
      return (
        <Link href={`/settings/billing/change?to=${id}`} className={`${ui.buttonSecondary} w-full`}>
          {id === "free" ? t("toFree") : t("moveDown", { plan: tPlan(id) })}
        </Link>
      );
    }
    if (!canBuy) {
      return (
        <Link href="/pricing" className={`${ui.buttonSecondary} w-full`}>
          {t("seePlans")}
        </Link>
      );
    }
    if (switchable) {
      return (
        <form action={`/${locale}/billing/change`} method="post">
          <button type="submit" name="plan" value={id} className={`${ui.buttonPrimary} w-full`}>
            {t("moveUp", { plan: tPlan(id) })}
          </button>
        </form>
      );
    }
    // A route, not a page: a plain link, so the router does not prefetch a checkout.
    return (
      <a href={`/${locale}/billing/checkout?plan=${id}&interval=${interval}`} className={`${ui.buttonPrimary} w-full`}>
        {tPrice("ctaPaid", { plan: tPlan(id) })}
      </a>
    );
  };

  return (
    <section aria-labelledby={headless ? undefined : "change-plan"} aria-label={headless ? t("changeTitle") : undefined} className="flex flex-col gap-4">
      {!headless && (
        <h2 id="change-plan" className={ui.h2}>
          {t("changeTitle")}
        </h2>
      )}
      <ul className="grid gap-4 md:grid-cols-3">
        {options.map((id) => {
          const plan = getPlan(id);
          const down = isDowngrade(current, id);
          const changes = down ? lostFeatures(current, id) : lostFeatures(id, current);
          const amount = id === "free" ? 0 : priceFor(id, interval);
          return (
            <li key={id} className={`flex flex-col gap-4 rounded-md border border-line bg-panel p-4 ${STRIPE[!down ? "good" : id === "free" ? "bad" : "warn"]}`}>
              <div className="flex items-start justify-between gap-3">
                <div className="flex flex-col gap-1">
                  <h3 className="font-display text-3xl leading-none font-bold">{tPlan(id)}</h3>
                  <p className="text-sm text-fg-2">
                    <span className="font-data">{money(format, amount)}</span> {interval === "year" ? tPrice("perYear") : tPrice("perMonth")}
                  </p>
                  <p className="pt-1">
                    <Badge tone={!down ? "good" : id === "free" ? "bad" : "warn"} icon={down ? "minus" : "plus"}>
                      {changes.length} <span className="sr-only">{down ? t("loses") : t("gains")}</span>
                    </Badge>
                  </p>
                </div>
                <CoverageDial plan={id} from={down ? current : undefined} className="size-20" />
              </div>
              <ul aria-label={down ? t("loses") : t("gains")} className="grid grid-cols-2 gap-x-3 gap-y-2.5">
                {changes.map((f) => (
                  <li key={f} className="flex min-w-0 items-center gap-2">
                    <IconTile name={f} className="size-8" />
                    <span className="flex min-w-0 flex-col">
                      <span className="truncate text-xs text-fg-2">{t(`short.${f}`)}</span>
                      <span className="flex flex-wrap items-center gap-x-1 font-data text-xs">
                        <span className="text-fg-3">{planValue(getPlan(current), f, tPrice, format)}</span>
                        <Icon name="arrow" className={`size-3 ${down ? "text-bad" : "text-good"}`} />
                        <span className="font-semibold text-fg">{planValue(plan, f, tPrice, format)}</span>
                      </span>
                    </span>
                  </li>
                ))}
              </ul>
              <div className="mt-auto pt-1">{action(id, down)}</div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
