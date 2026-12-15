import { getPlan, isPaidPlanId, priceFor, type PlanId } from "@geomaster/plans";
import type { Metadata } from "next";
import { getFormatter, getTranslations } from "next-intl/server";
import { redirect } from "next/navigation";
import { Suspense } from "react";

import { CoverageDial } from "@/components/plan-art";
import { Badge, STRIPE, Tag } from "@/components/ui/badge";
import { Icon, IconTile } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { billingContext } from "@/lib/billing-context";
import { currentLocale } from "@/lib/locale";
import {
  affectsNow,
  droppedEngines,
  droppedLanguages,
  exceeds,
  featureSize,
  isDowngrade,
  isSwitchTarget,
  lostFeatures,
  measuredLanguages,
  planEngines,
  smallerPaidPlan,
  usedOf,
  type PlanFeature,
} from "@/lib/plan-change";
import { money, planValue } from "@/lib/plan-text";
import { planUsage } from "@/lib/plan-usage";
import { requireSession } from "@/lib/session";

const CONTACT_EMAIL = "hello@geo-masterizer.com";

type SearchParams = Promise<{ to?: string }>;

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("Billing");
  return { title: t("changeTitle") };
}

/**
 * Before moving to a smaller plan (specs/billing T13, REQ-33, REQ-34): everything the customer loses,
 * measured against what they use today, what they keep, and from when. Both ways out are one click.
 */
export default async function ChangePlanPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("Billing");
  return (
    <div className="mx-auto flex w-full max-w-5xl flex-col gap-6">
      <Suspense fallback={<p role="status">{t("loading")}</p>}>
        <ChangePlan searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function ChangePlan({ searchParams }: { searchParams: SearchParams }) {
  const [locale, { to }] = await Promise.all([currentLocale(), searchParams]);
  const billingPage = `/${locale}/settings/billing`;
  if (!isSwitchTarget(to)) redirect(billingPage);
  const session = await requireSession(locale, `/settings/billing/change?to=${to}`);
  const [t, tPrice, tPlan, tEngine, tLanguage, format, context] = await Promise.all([
    getTranslations("Billing"),
    getTranslations("Pricing"),
    getTranslations("Plans"),
    getTranslations("Engines"),
    getTranslations("Languages"),
    getFormatter(),
    billingContext(session),
  ]);
  if (!context) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const { planId: from, interval, sub } = context;
  if (!context.switchable || !isDowngrade(from, to)) redirect(billingPage);

  const usage = await planUsage(context.accountId);
  const [current, next] = [getPlan(from), getPlan(to)];
  const [fromName, toName] = [tPlan(from), tPlan(to)];
  const date = sub?.currentPeriodEnd ? format.dateTime(new Date(sub.currentPeriodEnd), { dateStyle: "long" }) : t("change.periodEnd");
  const alternative = to === "free" ? smallerPaidPlan(from) : null;
  const price = (id: PlanId) =>
    `${money(format, isPaidPlanId(id) ? priceFor(id, interval) : 0)} ${interval === "year" ? tPrice("perYear") : tPrice("perMonth")}`;

  /** What this loss means for this account; the wording follows what core really does above a limit. */
  const detail = (feature: PlanFeature): string => {
    const used = exceeds(feature, usage, to);
    const limit = featureSize(next, feature);
    switch (feature) {
      case "domains":
        return used ? t("change.loss.domainsOver", { used, limit }) : t("change.loss.domains");
      case "prompts":
        return used ? t("change.loss.promptsOver", { used, limit }) : t("change.loss.prompts");
      case "engines":
        return t("change.loss.engines", { names: format.list(droppedEngines(from, to).map((e) => tEngine(e))) });
      case "languages": {
        const names = droppedLanguages(usage, to).map((l) => (locale === "es" || locale === "fr" ? tLanguage(l).toLowerCase() : tLanguage(l)));
        return names.length ? t("change.loss.languagesOver", { names: format.list(names) }) : t("change.loss.languages");
      }
      case "scans":
        return t("change.loss.scans");
      case "competitors":
        return used ? t("change.loss.competitorsOver", { used }) : t("change.loss.competitors");
      case "history":
        return limit === 0 ? t("change.loss.historyNone") : t("change.loss.history", { months: limit });
      case "recommendations":
        return used ? t("change.loss.recommendationsOver", { used, limit }) : t("change.loss.recommendations");
      case "verification":
        return t("change.loss.verification");
      case "consulting":
        return t("change.loss.consulting");
      default:
        return "";
    }
  };

  // Most critical first: what changes something they have today, then ceilings they do not reach.
  const lost = lostFeatures(from, to).map((feature) => ({ feature, now: affectsNow(feature, usage, to) }));
  const losses = [...lost.filter((l) => l.now), ...lost.filter((l) => !l.now)];
  const hits = lost.filter((l) => l.now).length;

  /** What stays and what goes, drawn: names as tags, sizes as a bar with today's use marked. */
  const picture = (feature: PlanFeature) => {
    if (feature === "engines") {
      const gone = droppedEngines(from, to);
      return (
        <p className="flex flex-wrap gap-1">
          {planEngines(from).map((e) => (
            <Tag key={e} gone={gone.includes(e)}>
              {tEngine(e)}
            </Tag>
          ))}
        </p>
      );
    }
    if (feature === "languages" && usage.projects > 0) {
      const gone = droppedLanguages(usage, to);
      return (
        <p className="flex flex-wrap gap-1">
          {measuredLanguages(usage).map((l) => (
            <Tag key={l} gone={gone.includes(l)} title={tLanguage(l)}>
              <span aria-hidden="true">{l.toUpperCase()}</span>
              <span className="sr-only">{tLanguage(l)}</span>
            </Tag>
          ))}
        </p>
      );
    }
    const [before, after] = [featureSize(current, feature), featureSize(next, feature)];
    if (!Number.isFinite(before) || before <= 1) return null;
    const used =
      feature === "prompts" ? usage.maxPrompts : feature === "recommendations" ? usage.maxOpenRecommendations : usedOf(feature, usage);
    return (
      <span aria-hidden="true" className="relative flex h-2 rounded-full bg-[repeating-linear-gradient(135deg,var(--gm-bad)_0_2px,transparent_2px_6px)]">
        <span className="h-full rounded-full bg-you" style={{ width: `${(after / before) * 100}%` }} />
        {used !== null && used > 0 && (
          <span className="absolute -top-1 h-4 w-0.5 bg-fg" style={{ left: `calc(${Math.min(100, (used / before) * 100)}% - 1px)` }} />
        )}
      </span>
    );
  };

  const dial = (plan: PlanId, name: string, before?: PlanId) => (
    <figure className="flex min-w-0 flex-col items-center gap-2 text-center">
      <CoverageDial plan={plan} from={before} className="w-full max-w-44" />
      <figcaption className="flex flex-col">
        <span className="font-display text-2xl font-bold">{name}</span>
        <span className="font-data text-xs text-fg-2">{price(plan)}</span>
      </figcaption>
    </figure>
  );

  return (
    <>
      <section className="grid items-center gap-8 rounded-md border border-line bg-panel p-5 sm:p-8 lg:grid-cols-[1fr_26rem]">
        <div className="flex flex-col items-start gap-4">
          <Link href="/settings/billing" className={`text-sm text-fg-2 ${ui.link}`}>
            {t("change.back")}
          </Link>
          <h1 className="font-display text-4xl leading-none font-bold text-balance sm:text-5xl">
            {to === "free" ? t("change.titleCancel", { plan: fromName }) : t("change.title", { plan: toName })}
          </h1>
          <p className="max-w-[34em] text-fg-2">{t("change.lead", { plan: fromName, date })}</p>
          <p className="flex flex-wrap gap-2">
            {hits > 0 && (
              <Badge tone="bad" icon="minus">
                {t("change.now", { count: hits })}
              </Badge>
            )}
            {losses.length > hits && <Badge>{t("change.ceiling", { count: losses.length - hits })}</Badge>}
          </p>
          <Link href="/settings/billing" className={ui.buttonPrimary}>
            {t("change.keepButton", { plan: fromName })}
          </Link>
        </div>
        <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-3">
          {dial(from, fromName)}
          <Icon name="arrow" className="size-7 text-fg-3" />
          {dial(to, toName, from)}
          <p className="col-span-3 text-center text-xs text-fg-3">{t("change.dialHint")}</p>
        </div>
      </section>

      <section aria-labelledby="loses" className="flex flex-col gap-4">
        <h2 id="loses" className={ui.h2}>
          {t("change.losesTitle")}
        </h2>
        <ul className="grid gap-2.5 sm:grid-cols-2">
          {losses.map(({ feature, now }) => (
            <li key={feature} className={`flex flex-col gap-3 rounded-md border border-line bg-panel p-4 ${STRIPE[now ? "bad" : "neutral"]}`}>
              <div className="flex flex-wrap items-center gap-3">
                <IconTile name={feature} tone={now ? "bg-bad/10 text-bad" : undefined} />
                <div className="flex flex-1 flex-col items-start gap-1">
                  <h3 className="text-sm leading-tight font-semibold">{t(`short.${feature}`)}</h3>
                  <Badge tone={now ? "bad" : "neutral"}>{now ? t("change.nowBadge") : t("change.ceilingBadge")}</Badge>
                </div>
                <p className="ml-auto flex items-center justify-end gap-x-1.5 font-display text-xl whitespace-nowrap sm:text-2xl leading-none font-bold">
                  <span className="text-fg-3 line-through decoration-1">
                    <span className="sr-only">{fromName}: </span>
                    {planValue(current, feature, tPrice, format)}
                  </span>
                  <Icon name="arrow" className="size-4 text-fg-3" />
                  <span>
                    <span className="sr-only">{toName}: </span>
                    {planValue(next, feature, tPrice, format)}
                  </span>
                </p>
              </div>
              {picture(feature)}
              <p className="text-sm text-fg-2">{detail(feature)}</p>
            </li>
          ))}
        </ul>
      </section>

      <section aria-labelledby="keeps" className="flex flex-col gap-4">
        <h2 id="keeps" className={ui.h2}>
          {t("change.keepsTitle")}
        </h2>
        <ul className="grid gap-2.5 sm:grid-cols-3">
          <li className="flex items-center gap-3 rounded-md border border-line border-l-4 border-l-good bg-panel p-4 text-sm text-fg-2">
            <IconTile name="answers" tone="bg-good/10 text-good" />
            {t("change.keepData")}
          </li>
          <li className="flex items-center gap-3 rounded-md border border-line border-l-4 border-l-good bg-panel p-4 text-sm text-fg-2">
            <IconTile name="calendar" tone="bg-good/10 text-good" />
            {t("change.keepUntil", { plan: fromName, date })}
          </li>
          <li className="flex items-center gap-3 rounded-md border border-line border-l-4 border-l-good bg-panel p-4 text-sm text-fg-2">
            <IconTile name="scans" tone="bg-good/10 text-good" />
            {t("change.keepBack")}
          </li>
        </ul>
      </section>

      {alternative && (
        <section aria-labelledby="alternative" className="flex flex-wrap items-center gap-5 rounded-md border border-line bg-panel p-4 border-l-4 border-l-you">
          <CoverageDial plan={alternative} from={from} className="size-20 shrink-0" />
          <div className="flex min-w-52 flex-1 flex-col gap-1">
            <h2 id="alternative" className={ui.h2}>
              {t("change.alternativeTitle")}
            </h2>
            <p className="text-sm text-fg-2">{t("change.alternativeBody", { plan: tPlan(alternative), price: price(alternative) })}</p>
          </div>
          <Link href={`/settings/billing/change?to=${alternative}`} className={ui.buttonSecondary}>
            {t("change.alternativeButton", { plan: tPlan(alternative) })}
          </Link>
        </section>
      )}

      <section className="flex flex-col gap-3 border-t border-line pt-6">
        <div className="flex flex-wrap gap-3">
          <Link href="/settings/billing" className={ui.buttonPrimary}>
            {t("change.keepButton", { plan: fromName })}
          </Link>
          <form action={`/${locale}/billing/change`} method="post">
            <button type="submit" name="plan" value={to} className={ui.buttonSecondary}>
              {to === "free" ? t("change.cancelButton") : t("change.continueButton", { plan: toName })}
            </button>
          </form>
        </div>
        <p className="text-sm text-fg-3">{t("change.hint")}</p>
        <p className="text-sm text-fg-2">
          {t("change.help")}{" "}
          <a href={`mailto:${CONTACT_EMAIL}`} className="font-semibold text-fg underline underline-offset-4">
            {CONTACT_EMAIL}
          </a>
        </p>
      </section>
    </>
  );
}
