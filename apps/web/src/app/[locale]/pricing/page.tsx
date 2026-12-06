import {
  annualMonthsFree,
  billing,
  defaultCurrency,
  earlyBirdPrice,
  getPlan,
  monthlyPrice,
  paidPlans,
  priceFor,
  type BillingInterval,
  type Currency,
  type PaidPlanId,
  type Plan,
} from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import { currentLocale } from "@/lib/locale";
import { jsonLd, openGraphBase, organization, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";

const CONTACT_EMAIL = "hello@geo-masterizer.com";

type RowKey =
  | "domains"
  | "prompts"
  | "engines"
  | "languages"
  | "scans"
  | "competitors"
  | "history"
  | "recommendations"
  | "verification"
  | "artifacts"
  | "seats"
  | "consulting";

/** Which price block shows for the checked interval and currency (literal class names so Tailwind sees them). */
const SHOW: Record<`${BillingInterval}-${Currency}`, string> = {
  "month-CHF":
    "hidden group-has-[#iv-month:checked]/p:group-has-[#cur-CHF:checked]/p:block",
  "month-EUR":
    "hidden group-has-[#iv-month:checked]/p:group-has-[#cur-EUR:checked]/p:block",
  "year-CHF":
    "hidden group-has-[#iv-year:checked]/p:group-has-[#cur-CHF:checked]/p:block",
  "year-EUR":
    "hidden group-has-[#iv-year:checked]/p:group-has-[#cur-EUR:checked]/p:block",
};
const VARIANTS = (["month", "year"] as const).flatMap((interval) =>
  billing.currencies.map((currency) => ({ interval, currency })),
);

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale, format] = await Promise.all([
    getTranslations("Pricing"),
    currentLocale(),
    getFormatter(),
  ]);
  const currency = defaultCurrency(locale);
  const from = paidPlans()[0];
  const description = t("metaDescription", {
    price: money(
      format,
      monthlyPrice(from.id as PaidPlanId, currency),
      currency,
    ),
  });
  return {
    title: t("metaTitle"),
    description,
    alternates: localeAlternates(locale, "/pricing"),
    openGraph: {
      ...openGraphBase(locale),
      type: "website",
      title: t("metaTitle"),
      description,
      url: `/${locale}/pricing`,
      images: `/${locale}/opengraph-image`,
    },
  };
}

type Formatter = Awaited<ReturnType<typeof getFormatter>>;

/** Whole amounts without decimals, early-bird amounts with cents. */
function money(format: Formatter, amount: number, currency: Currency): string {
  const digits = Number.isInteger(amount) ? 0 : 2;
  return format.number(amount, {
    style: "currency",
    currency,
    minimumFractionDigits: digits,
    maximumFractionDigits: digits,
  });
}

/** Product + Offer per paid plan in both currencies, monthly and yearly, and the FAQ (REQ-5). */
function pricingJsonLd(
  locale: string,
  faq: { q: string; a: string }[],
): string {
  const base = siteUrl();
  const org = organization(base);
  const products = paidPlans().map((plan) => {
    const id = plan.id as PaidPlanId;
    const offers = billing.currencies.flatMap((currency) =>
      (["month", "year"] as const).map((interval) => ({
        "@type": "Offer",
        price: priceFor(id, currency, interval),
        priceCurrency: currency,
        url: `${base}/${locale}/pricing`,
        priceSpecification: {
          "@type": "UnitPriceSpecification",
          price: priceFor(id, currency, interval),
          priceCurrency: currency,
          valueAddedTaxIncluded: false,
          unitCode: interval === "year" ? "ANN" : "MON",
        },
      })),
    );
    return {
      "@type": "Product",
      name: `${SITE_NAME} ${plan.id}`,
      brand: { "@id": org["@id"] },
      offers,
    };
  });
  const faqPage = {
    "@type": "FAQPage",
    mainEntity: faq.map((item) => ({
      "@type": "Question",
      name: item.q,
      acceptedAnswer: { "@type": "Answer", text: item.a },
    })),
  };
  return jsonLd([org, ...products, faqPage]);
}

/** Public pricing page (specs/billing T4, REQ-1..7): every price and limit comes from plans.json. */
export default async function PricingPage() {
  const [t, tPlan, format, locale] = await Promise.all([
    getTranslations("Pricing"),
    getTranslations("Plans"),
    getFormatter(),
    currentLocale(),
  ]);
  const initialCurrency = defaultCurrency(locale);
  const earlyBird = billing.earlyBird;
  const free = getPlan("free");
  const enterprise = getPlan("enterprise");
  const paid = paidPlans();
  const faq = ([1, 2, 3, 4] as const).map((i) => ({
    q: t(`faq.q${i}`),
    a: t(`faq.a${i}`),
  }));

  const features = (plan: Plan): string[] => {
    const list = [
      t("feature.domains", { count: plan.domains ?? 0 }),
      t("feature.prompts", { count: plan.prompts ?? 0 }),
      t("feature.engines", { count: plan.engines }),
      t("feature.languages", { count: plan.languages }),
      plan.scanFrequency === "once" ? t("feature.once") : t("feature.weekly"),
      t("feature.competitors", { count: plan.competitorsPerDomain ?? 0 }),
      plan.historyMonths === 0
        ? t("feature.noHistory")
        : plan.historyMonths === null
          ? t("feature.unlimitedHistory")
          : t("feature.history", { count: plan.historyMonths }),
      t("feature.recommendations", { count: plan.recommendationsVisible ?? 0 }),
    ];
    if (plan.recommendationVerification) list.push(t("feature.verification"));
    if (plan.artifactsPerMonth)
      list.push(t("feature.artifacts", { count: plan.artifactsPerMonth }));
    list.push(t("feature.seats", { count: plan.seats ?? 1 }));
    if (plan.consultingMinutesPerMonth)
      list.push(
        t("feature.consulting", { count: plan.consultingMinutesPerMonth }),
      );
    return list;
  };

  // Radio inputs drive the CSS variants below, so the page stays static and needs no client JavaScript (REQ-2).
  const option = (
    id: string,
    name: string,
    value: string,
    label: string,
    checked: boolean,
  ) => (
    <label className="cursor-pointer rounded-sm px-3 py-1.5 text-sm font-semibold text-fg-2 hover:text-fg has-checked:bg-you has-checked:text-you-ink has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-you">
      <input
        type="radio"
        id={id}
        name={name}
        value={value}
        defaultChecked={checked}
        className="sr-only"
      />
      {label}
    </label>
  );

  const cards = [free, ...paid];
  const limit = (n: number | null, unlimited = t("value.custom")) =>
    n === null ? unlimited : format.number(n);
  const rows: { key: RowKey; value: (plan: Plan) => string }[] = [
    { key: "domains", value: (p) => limit(p.domains) },
    { key: "prompts", value: (p) => limit(p.prompts) },
    { key: "engines", value: (p) => format.number(p.engines) },
    { key: "languages", value: (p) => format.number(p.languages) },
    {
      key: "scans",
      value: (p) =>
        p.scanFrequency === "once" ? t("value.once") : t("value.weekly"),
    },
    { key: "competitors", value: (p) => limit(p.competitorsPerDomain) },
    {
      key: "history",
      value: (p) =>
        p.historyMonths === 0
          ? t("value.none")
          : p.historyMonths === null
            ? t("value.unlimited")
            : t("value.months", { count: p.historyMonths }),
    },
    { key: "recommendations", value: (p) => limit(p.recommendationsVisible) },
    {
      key: "verification",
      value: (p) =>
        p.recommendationVerification ? t("value.yes") : t("value.no"),
    },
    {
      key: "artifacts",
      value: (p) =>
        p.artifactsPerMonth === 0
          ? t("value.none")
          : limit(p.artifactsPerMonth),
    },
    { key: "seats", value: (p) => limit(p.seats) },
    {
      key: "consulting",
      value: (p) =>
        p.consultingMinutesPerMonth === 0
          ? t("value.none")
          : p.consultingMinutesPerMonth === null
            ? t("value.custom")
            : t("value.minutes", { count: p.consultingMinutesPerMonth }),
    },
  ];
  const tablePlans = [...cards, enterprise];

  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{ __html: pricingJsonLd(locale, faq) }}
        />

        <form action={`/${locale}/billing/checkout`} method="get" className="group/p">
          <section
            aria-labelledby="pricing-title"
            className="mx-auto flex max-w-6xl flex-col gap-6 px-4 pt-12 pb-8 sm:px-6 lg:pt-16"
          >
            <h1
              id="pricing-title"
              className="font-display text-5xl leading-[0.95] font-bold text-balance uppercase sm:text-6xl"
            >
              {t("title")}
            </h1>
            <p className="max-w-[40em] text-lg text-fg-2">{t("lede")}</p>

            <div className="flex flex-wrap items-center gap-4">
              <fieldset className="flex gap-1 rounded-md border border-line-2 bg-panel p-1">
                <legend className="sr-only">{t("intervalLabel")}</legend>
                {option("iv-month", "interval", "month", t("monthly"), true)}
                {option("iv-year", "interval", "year", t("yearly"), false)}
              </fieldset>
              <span className="text-sm font-semibold text-good">
                {t("yearlySave", { months: annualMonthsFree() })}
              </span>
              <fieldset className="flex gap-1 rounded-md border border-line-2 bg-panel p-1 sm:ml-auto">
                <legend className="sr-only">{t("currencyLabel")}</legend>
                {billing.currencies.map((c) => (
                  <span key={c} className="contents">
                    {option(
                      `cur-${c}`,
                      "currency",
                      c,
                      c,
                      c === initialCurrency,
                    )}
                  </span>
                ))}
              </fieldset>
            </div>

            {earlyBird.open && (
              <p className="rounded-md border border-you bg-panel px-4 py-3 text-sm text-fg">
                {t("earlyBirdBanner", {
                  percent: earlyBird.percentOff,
                  months: earlyBird.durationMonths,
                  count: earlyBird.maxRedemptions,
                })}
              </p>
            )}
          </section>

          <section
            aria-label={t("title")}
            className="mx-auto grid max-w-6xl gap-4 px-4 sm:grid-cols-2 sm:px-6 lg:grid-cols-4"
          >
            {cards.map((plan) => {
              const isFree = plan.id === "free";
              const id = plan.id as PaidPlanId;
              const recommended = plan.id === "pro";
              return (
                <article
                  key={plan.id}
                  aria-labelledby={`plan-${plan.id}`}
                  className={`flex flex-col gap-4 rounded-md border bg-panel p-5 ${recommended ? "border-you shadow-[0_0_0_1px_var(--gm-you)]" : "border-line"}`}
                >
                  <header className="flex flex-col gap-1">
                    {recommended && (
                      <p className="text-xs font-semibold text-you">
                        {t("recommended")}
                      </p>
                    )}
                    <h2 id={`plan-${plan.id}`} className={ui.h2}>
                      {tPlan(plan.id)}
                    </h2>
                    <p className="min-h-[3em] text-sm text-fg-2">
                      {t(`tagline.${plan.id as "free" | PaidPlanId}`, {
                        minutes: plan.consultingMinutesPerMonth ?? 0,
                      })}
                    </p>
                  </header>
                  <div className="sm:min-h-[7.5rem]">
                    {isFree ? (
                      <p className="font-display text-4xl font-bold whitespace-nowrap">
                        {money(format, 0, initialCurrency)}
                      </p>
                    ) : (
                      VARIANTS.map(({ interval, currency }) => (
                        <div
                          key={`${interval}-${currency}`}
                          className={SHOW[`${interval}-${currency}`]}
                        >
                          <p className="flex items-baseline gap-1.5">
                            <span className="font-display text-4xl font-bold whitespace-nowrap">
                              {money(
                                format,
                                priceFor(id, currency, interval),
                                currency,
                              )}
                            </span>
                            <span className="text-sm text-fg-3">
                              {interval === "year"
                                ? t("perYear")
                                : t("perMonth")}
                            </span>
                          </p>
                          {interval === "year" && (
                            <p className="text-sm text-fg-3">
                              {t("billedYearly", {
                                amount: money(
                                  format,
                                  Math.round(
                                    (priceFor(id, currency, "year") / 12) * 100,
                                  ) / 100,
                                  currency,
                                ),
                              })}
                            </p>
                          )}
                          {earlyBird.open && (
                            <p className="text-sm font-semibold text-good">
                              {t("earlyBirdPrice", {
                                amount: money(
                                  format,
                                  earlyBirdPrice(id, currency, interval),
                                  currency,
                                ),
                                months: earlyBird.durationMonths,
                              })}
                            </p>
                          )}
                        </div>
                      ))
                    )}
                  </div>
                  {isFree ? (
                    <Link
                      href="/signin"
                      className={`${ui.buttonSecondary} w-full`}
                    >
                      {t("ctaFree")}
                    </Link>
                  ) : (
                    // Submits the plan with the chosen interval and currency to checkout, which signs the visitor in first if needed (REQ-7).
                    <button
                      type="submit"
                      name="plan"
                      value={plan.id}
                      className={`${recommended ? ui.buttonPrimary : ui.buttonSecondary} w-full`}
                    >
                      {t("ctaPaid", { plan: tPlan(plan.id) })}
                    </button>
                  )}
                  <ul className="flex flex-col gap-1.5 text-sm text-fg-2">
                    {features(plan).map((f) => (
                      <li key={f} className="flex gap-2">
                        <span aria-hidden="true" className="text-you">
                          ✓
                        </span>
                        {f}
                      </li>
                    ))}
                  </ul>
                </article>
              );
            })}
          </section>
        </form>

        <section
          aria-labelledby="plan-enterprise"
          className="mx-auto mt-4 max-w-6xl px-4 sm:px-6"
        >
          <div className="flex flex-col gap-3 rounded-md border border-line bg-panel p-5 sm:flex-row sm:items-center">
            <div className="flex flex-col gap-1">
              <h2 id="plan-enterprise" className={ui.h2}>
                {tPlan("enterprise")} · {t("custom")}
              </h2>
              <p className="text-sm text-fg-2">{t("tagline.enterprise")}</p>
            </div>
            <div className="flex flex-col gap-1 sm:ml-auto sm:items-end">
              <a
                href={`mailto:${CONTACT_EMAIL}`}
                className={ui.buttonSecondary}
              >
                {t("ctaEnterprise")}
              </a>
              <p className="text-sm text-fg-3">
                {t("enterpriseContact", { email: CONTACT_EMAIL })}
              </p>
            </div>
          </div>
          <p className="mt-3 text-sm text-fg-3">{t("vatNote")}</p>
        </section>

        <section
          aria-labelledby="compare-title"
          className="mx-auto max-w-6xl px-4 py-12 sm:px-6"
        >
          <h2 id="compare-title" className={`${ui.h2} mb-4`}>
            {t("compareTitle")}
          </h2>
          <div className="overflow-x-auto rounded-md border border-line bg-panel">
            <table className="w-full min-w-[640px] border-collapse text-sm">
              <thead>
                <tr className="border-b border-line bg-panel-2 text-fg-2">
                  <th
                    scope="col"
                    className="px-3 py-2.5 text-left font-semibold"
                  >
                    <span className="sr-only">{t("compareTitle")}</span>
                  </th>
                  {tablePlans.map((plan) => (
                    <th
                      key={plan.id}
                      scope="col"
                      className="px-3 py-2.5 text-right font-semibold"
                    >
                      {tPlan(plan.id)}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr
                    key={row.key}
                    className="border-b border-line last:border-0"
                  >
                    <th
                      scope="row"
                      className="px-3 py-2.5 text-left font-normal text-fg-2"
                    >
                      {t(`row.${row.key}`)}
                    </th>
                    {tablePlans.map((plan) => (
                      <Cell key={plan.id} value={row.value(plan)} />
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>

        <section
          aria-labelledby="faq-title"
          className="mx-auto max-w-3xl px-4 pb-16 sm:px-6"
        >
          <h2 id="faq-title" className={`${ui.h2} mb-4`}>
            {t("faqTitle")}
          </h2>
          <dl className="flex flex-col gap-5">
            {faq.map((item) => (
              <div key={item.q}>
                <dt className="font-semibold text-fg">{item.q}</dt>
                <dd className="mt-1 text-fg-2">{item.a}</dd>
              </div>
            ))}
          </dl>
        </section>
      </main>
      <SiteFooter />
    </>
  );
}

function Cell({ value }: { value: string }) {
  return (
    <td className="px-3 py-2.5 text-right font-data whitespace-nowrap">
      {value}
    </td>
  );
}
