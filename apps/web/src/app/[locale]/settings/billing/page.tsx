import { billing, getPlan, type PlanId } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { db } from "@/lib/db";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";
import { LIVE_STATUSES } from "@/lib/stripe";

type SearchParams = Promise<{ checkout?: string }>;
type Status = "active" | "trialing" | "past_due" | "canceled" | "unpaid" | "incomplete" | "incomplete_expired" | "paused";

/** Billing settings (specs/billing T8, REQ-19..22, REQ-26). */
export default async function BillingPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("Billing");
  return (
    <div className="mx-auto flex w-full max-w-2xl flex-col gap-6">
      <h1 className={ui.h1}>{t("title")}</h1>
      <Suspense fallback={<p role="status">{t("loading")}</p>}>
        <BillingPanel searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function BillingPanel({ searchParams }: { searchParams: SearchParams }) {
  const locale = await currentLocale();
  const session = await requireSession(locale, "/settings/billing");
  const [t, tPlan, format, params] = await Promise.all([getTranslations("Billing"), getTranslations("Plans"), getFormatter(), searchParams]);
  const core = await coreFor(session);
  const [{ data: account }, { data: current }] = await Promise.all([core.GET("/v1/account"), core.GET("/v1/billing")]);
  if (!account || !current) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const { rows } = await db.query<{ role: string }>("SELECT role FROM account_member WHERE account_id = $1 AND user_id = $2", [
    account.id,
    session.user.id,
  ]);
  const owner = rows[0]?.role === "owner";
  const planId = (current.planId ?? "free") as PlanId;
  const plan = tPlan(planId);
  const sub = current.subscription;
  const status = sub?.status as Status | undefined;
  const live = Boolean(status && LIVE_STATUSES.has(status));
  const granted = planId !== "free" && (!live || sub?.planId !== planId);
  const date = (iso?: string) => (iso ? format.dateTime(new Date(iso), { dateStyle: "long" }) : "");

  return (
    <div className="flex flex-col gap-4">
      {params.checkout === "success" && (
        <p role="status" className="rounded-md border border-good bg-panel px-4 py-3 text-sm text-fg">
          {t("checkoutSuccess")}
        </p>
      )}
      {status === "past_due" && (
        <p role="alert" className="rounded-md border border-warn bg-panel px-4 py-3 text-sm text-fg">
          {t("pastDue", { plan })}
        </p>
      )}

      <section aria-labelledby="current-plan" className={`${ui.card} flex flex-col gap-4 p-5`}>
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 id="current-plan" className={ui.h2}>
            {t("currentPlan")}: {plan}
          </h2>
          {status && <span className={ui.chip}>{t(`statusValue.${status}`)}</span>}
        </div>

        {sub && live && !granted && (
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-sm">
            <dt className="text-fg-3">{t("interval")}</dt>
            <dd>{sub.billingInterval === "year" ? t("year") : t("month")}</dd>
            <dt className="text-fg-3">{t("currency")}</dt>
            <dd>{sub.currency?.toUpperCase()}</dd>
            {sub.currentPeriodEnd && (
              <>
                <dt className="sr-only">{t("status")}</dt>
                <dd className="col-span-2 text-fg-2">{sub.cancelAtPeriodEnd ? t("ends", { date: date(sub.currentPeriodEnd) }) : t("renews", { date: date(sub.currentPeriodEnd) })}</dd>
              </>
            )}
          </dl>
        )}

        {granted && <p className="text-sm text-fg-2">{t("granted", { plan })}</p>}
        {!granted && !live && <p className="text-sm text-fg-2">{t("noSubscription", { plan })}</p>}

        {!owner ? (
          <p className="text-sm text-fg-3">{t("ownerOnly")}</p>
        ) : sub ? (
          <form action={`/${locale}/billing/portal`} method="post" className="flex flex-col gap-2">
            <button type="submit" className={`${ui.buttonPrimary} self-start`}>
              {status === "past_due" ? t("updateCard") : t("manage")}
            </button>
            <p className="text-sm text-fg-3">{t("manageHint")}</p>
          </form>
        ) : null}
        {owner && !live && !granted && (
          <Link href="/pricing" className={`${sub ? ui.buttonSecondary : ui.buttonPrimary} self-start`}>
            {t("seePlans")}
          </Link>
        )}
        {getPlan(planId).consultingMinutesPerMonth && billing.consultingBookingUrl ? (
          <a href={billing.consultingBookingUrl} className={`text-sm font-semibold text-fg ${ui.link}`}>
            {t("consulting")}
          </a>
        ) : null}
      </section>
    </div>
  );
}
