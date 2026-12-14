import { billing as offer, getPlan, isPaidPlanId, priceFor } from "@geomaster/plans";
import type { Metadata } from "next";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { CoverageDial, PaymentsArt } from "@/components/plan-art";
import { Badge, STRIPE, type Tone } from "@/components/ui/badge";
import { Icon, IconTile } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { billingContext } from "@/lib/billing-context";
import { currentLocale } from "@/lib/locale";
import { isDowngrade, isSwitchTarget } from "@/lib/plan-change";
import { money } from "@/lib/plan-text";
import { planUsage } from "@/lib/plan-usage";
import { requireSession } from "@/lib/session";
import { billingEnabled, scheduledPlan } from "@/lib/stripe";

import { SettingsNav } from "../settings-nav";
import { PlanIncludes } from "./plan-includes";
import { PlanOptions } from "./plan-options";

type SearchParams = Promise<{ checkout?: string; changed?: string; to?: string }>;
type Status = "active" | "trialing" | "past_due" | "canceled" | "unpaid" | "incomplete" | "incomplete_expired" | "paused";

const STATUS_TONE: Record<Status, Tone> = {
  active: "good",
  trialing: "you",
  past_due: "bad",
  unpaid: "bad",
  canceled: "neutral",
  incomplete: "warn",
  incomplete_expired: "neutral",
  paused: "warn",
};

const DAY = 86_400_000;

/** Days until the paid period ends and how much of it is left, for the meter. */
function period(end: string, interval: "month" | "year") {
  const days = Math.max(0, Math.ceil((new Date(end).getTime() - Date.now()) / DAY));
  const length = interval === "year" ? 365 : 30;
  return { days, left: Math.min(100, (days / length) * 100) };
}

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("Billing");
  return { title: t("title") };
}

/** Billing settings: the plan and what it offers (specs/billing T8, T13, REQ-19..22, REQ-26, REQ-31). */
export default async function BillingPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("Billing");
  return (
    <div className="mx-auto flex w-full max-w-5xl flex-col gap-6">
      <h1 className={ui.h1}>{t("title")}</h1>
      <SettingsNav current="billing" />
      <Suspense fallback={<p role="status">{t("loading")}</p>}>
        <BillingPanel searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function BillingPanel({ searchParams }: { searchParams: SearchParams }) {
  const locale = await currentLocale();
  const session = await requireSession(locale, "/settings/billing");
  const [t, tPrice, tPlan, format, params, context] = await Promise.all([
    getTranslations("Billing"),
    getTranslations("Pricing"),
    getTranslations("Plans"),
    getFormatter(),
    searchParams,
    billingContext(session),
  ]);
  if (!context) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const { planId, sub, live, granted, owner, interval } = context;
  const [usage, next] = await Promise.all([
    planUsage(context.accountId),
    context.switchable && sub?.stripeSubscriptionId && billingEnabled() ? scheduledPlan(sub.stripeSubscriptionId) : null,
  ]);
  const plan = getPlan(planId);
  const name = tPlan(planId);
  const status = sub?.status as Status | undefined;
  const paying = live && !granted;
  const date = sub?.currentPeriodEnd ? format.dateTime(new Date(sub.currentPeriodEnd), { dateStyle: "long" }) : null;
  // Already going to Free or to a smaller plan: say so, and offer the way back instead of more changes.
  const leaving =
    !paying || !date
      ? null
      : sub?.cancelAtPeriodEnd
        ? t("ending", { plan: name, date })
        : next && next !== planId
          ? t("scheduled", { plan: name, next: tPlan(next), date })
          : null;
  const cycle = paying && sub?.currentPeriodEnd ? period(sub.currentPeriodEnd, interval) : null;
  const portal = `/${locale}/billing/portal`;
  const changedTo = isSwitchTarget(params.to) ? params.to : null;
  const notice =
    params.checkout === "success"
      ? t("checkoutSuccess")
      : params.changed === "up" && changedTo
        ? t("changed.up", { plan: tPlan(changedTo) })
        : params.changed === "down" && changedTo && date && isDowngrade(planId, changedTo)
          ? t("changed.down", { current: name, plan: tPlan(changedTo), date })
          : params.changed === "cancel" && date
            ? t("changed.cancel", { current: name, date })
            : null;

  return (
    <div className="flex flex-col gap-6">
      {notice && (
        <p role="status" className="flex items-start gap-3 rounded-md border border-good bg-panel px-4 py-3 text-sm text-fg">
          <Icon name="check" className="size-5 text-good" />
          {notice}
        </p>
      )}
      {status === "past_due" && (
        <p role="alert" className="rounded-md border border-warn bg-panel px-4 py-3 text-sm text-fg">
          {t("pastDue", { plan: name })}
        </p>
      )}

      <section
        aria-labelledby="current-plan"
        className={`grid items-center gap-6 rounded-md border border-line bg-panel p-5 sm:grid-cols-[1fr_auto] sm:px-7 ${STRIPE[leaving ? "warn" : status === "past_due" ? "bad" : "you"]}`}
      >
        <div className="flex flex-col items-start gap-4">
          <div className="flex flex-wrap items-center gap-3 text-sm text-fg-2">
            {t("currentPlan")}
            {status && !granted && (
              <Badge tone={STATUS_TONE[status]} icon={status === "active" ? "check" : undefined}>
                {t(`statusValue.${status}`)}
              </Badge>
            )}
          </div>
          <h2 id="current-plan" className="font-display text-6xl leading-none font-bold sm:text-7xl">
            {name}
          </h2>
          {planId !== "beta" && (
            <p className="max-w-[34em] text-fg-2">{tPrice(`tagline.${planId}`, { minutes: plan.consultingMinutesPerMonth ?? 0 })}</p>
          )}

          {paying && isPaidPlanId(planId) && (
            <p className="flex items-baseline gap-1.5">
              <span className="font-display text-3xl leading-none font-bold">{money(format, priceFor(planId, interval))}</span>
              <span className="text-sm text-fg-2">{interval === "year" ? tPrice("perYear") : tPrice("perMonth")}</span>
            </p>
          )}
          {cycle && (
            <div className="flex w-full max-w-sm flex-col gap-1.5">
              <span aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-line-2">
                <span className={`block h-full rounded-full ${leaving ? "bg-warn" : "bg-you"}`} style={{ width: `${cycle.left}%` }} />
              </span>
              <span className="flex flex-wrap items-center justify-between gap-x-3 text-xs text-fg-2">
                {!leaving && date && (
                  <span className="flex items-center gap-1.5">
                    <Icon name="calendar" className="size-4 text-fg-3" />
                    {t("renews", { date })}
                  </span>
                )}
                <span className="font-data">{t("daysLeft", { count: cycle.days })}</span>
              </span>
            </div>
          )}
          {granted && <p className="text-sm text-fg-2">{t("granted", { plan: name })}</p>}
          {!granted && !live && <p className="text-sm text-fg-2">{t("noSubscription", { plan: name })}</p>}
          {leaving && !notice && (
            <p className="flex items-start gap-2.5 text-sm font-medium">
              <Icon name="calendar" className="size-5 text-fg-3" />
              {leaving}
            </p>
          )}
          {!owner && <p className="text-sm text-fg-3">{t("ownerOnly")}</p>}

          {owner && sub && (leaving || status === "past_due") && (
            <form action={portal} method="post">
              <button type="submit" className={ui.buttonPrimary}>
                {leaving ? t("change.keepButton", { plan: name }) : t("updateCard")}
              </button>
            </form>
          )}
          {plan.consultingMinutesPerMonth && offer.consultingBookingUrl ? (
            <a href={offer.consultingBookingUrl} className={`text-sm font-semibold text-fg ${ui.link}`}>
              {t("consulting")}
            </a>
          ) : null}
        </div>
        <figure className="mx-auto flex w-60 flex-col items-center gap-3 text-center sm:w-64">
          <CoverageDial plan={planId} className="w-52" />
          <figcaption className="flex flex-col gap-1">
            <span className="font-data text-sm">{t("coverage", { engines: plan.engines, languages: plan.languages })}</span>
            <span className="text-xs text-fg-3">{t("coverageHint")}</span>
          </figcaption>
        </figure>
      </section>

      <PlanIncludes plan={plan} usage={usage} />

      {owner && !granted && !leaving && (
        <PlanOptions current={planId} interval={interval} switchable={context.switchable} canBuy={billingEnabled()} locale={locale} />
      )}

      {owner && sub && (
        <section aria-labelledby="payments" className="grid items-center gap-5 rounded-md border border-line bg-panel p-5 sm:grid-cols-[1fr_auto] sm:p-6">
          <div className="flex flex-col items-start gap-4">
            <h2 id="payments" className={ui.h2}>
              {t("paymentsTitle")}
            </h2>
            <ul className="flex flex-wrap gap-x-6 gap-y-3 text-sm">
              {(["card", "invoice", "calendar"] as const).map((key) => (
                <li key={key} className="flex items-center gap-3">
                  <IconTile name={key} tone="bg-you/10 text-you" className="size-9" />
                  {t(`payments.${key}`)}
                </li>
              ))}
            </ul>
            <form action={portal} method="post" className="flex flex-col items-start gap-2">
              <button type="submit" className={ui.buttonSecondary}>
                {t("manage")}
                <Icon name="arrow" className="size-4" />
              </button>
              <p className="text-sm text-fg-3">{t("stripeHint")}</p>
            </form>
          </div>
          <PaymentsArt className="hidden w-40 sm:block" />
        </section>
      )}

      {owner && granted && !sub && (
        <Link href="/pricing" className={`${ui.buttonSecondary} self-start`}>
          {t("seePlans")}
        </Link>
      )}
    </div>
  );
}
