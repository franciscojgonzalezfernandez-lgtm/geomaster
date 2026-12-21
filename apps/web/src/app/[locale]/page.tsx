import { plans } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";

import type { Metadata } from "next";
import { Suspense } from "react";

import { AccountLink } from "@/components/account-link";
import { HeroRadar } from "@/components/hero-radar";
import { LiveAnswer } from "@/components/landing/live-answer";
import { ScanBand } from "@/components/landing/scan-band";
import { ScoreDemo, type ScoreDemoData } from "@/components/landing/score-demo";
import { Statement } from "@/components/landing/statement";
import { Ticker } from "@/components/landing/ticker";
import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { Disclosure } from "@/components/ui/disclosure";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { routing } from "@/i18n/routing";
import { currentLocale } from "@/lib/locale";
import { jsonLd, openGraphBase, organization, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";

import type { RadarEngine } from "@/lib/radar";

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale] = await Promise.all([getTranslations("Metadata"), currentLocale()]);
  return {
    alternates: localeAlternates(locale),
    openGraph: { ...openGraphBase(locale), type: "website", title: t("title"), description: t("description"), url: `/${locale}` },
  };
}

/** JSON-LD Organization + WebSite + SoftwareApplication + FAQPage with the self-serve prices from plans.json (NFR-09, FR-BIL-03). */
function homeJsonLd(locale: string, description: string, faq: { q: string; a: string }[]): string {
  const base = siteUrl();
  const org = organization(base);
  const offers = plans
    .filter((plan) => plan.selfServe && plan.priceChfMonthly !== null)
    .map((plan) => ({ "@type": "Offer", name: plan.id, price: plan.priceChfMonthly, priceCurrency: "CHF" }));
  return jsonLd([
    org,
    { "@type": "WebSite", "@id": `${base}/#website`, name: SITE_NAME, url: base, inLanguage: locale, publisher: { "@id": org["@id"] } },
    {
      "@type": "SoftwareApplication",
      name: SITE_NAME,
      url: `${base}/${locale}`,
      description,
      applicationCategory: "BusinessApplication",
      operatingSystem: "Web",
      inLanguage: routing.locales,
      publisher: { "@id": org["@id"] },
      offers,
    },
    {
      "@type": "FAQPage",
      inLanguage: locale,
      mainEntity: faq.map((item) => ({ "@type": "Question", name: item.q, acceptedAnswer: { "@type": "Answer", text: item.a } })),
    },
  ]);
}

/** Demo scan for the hero radar; labelled as demo data on the page. Engine names are product names. */
const DEMO: RadarEngine[] = [
  { label: "ChatGPT", done: 18, failed: 0, total: 24 },
  { label: "Gemini", done: 15, failed: 1, total: 24 },
  { label: "Claude", done: 13, failed: 0, total: 24 },
];

/** Demo GEO Score for the landing card; labelled as demo data on the page. */
const SCORE_DEMO: ScoreDemoData = {
  score: 47,
  low: 41,
  high: 53,
  engines: [
    { label: "ChatGPT", percent: 42 },
    { label: "Gemini", percent: 35 },
    { label: "Claude", percent: 51 },
  ],
};

const SCAN_STEPS = ["questions", "ask", "count", "act"] as const;

/** Domains the demo answer cites; labelled as demo data on the page. */
const DEMO_CITED = ["rideflumserberg.ch", "flumserberg.ch", "tripadvisor.ch"];

const FAQ = [1, 2, 3, 4] as const;

/** Engines, measurement languages and markets for the ticker, named in the visitor's language. */
function tickerItems(locale: string): string[] {
  const languages = new Intl.DisplayNames([locale], { type: "language" });
  const regions = new Intl.DisplayNames([locale], { type: "region" });
  return [
    ...DEMO.map((engine) => engine.label),
    ...routing.locales.map((code) => languages.of(code) ?? code),
    ...["CH", "DE", "AT", "ES"].map((code) => regions.of(code) ?? code),
  ];
}

/** Landing (specs/web-design T8): headline, domain field and the live answer radar on demo data. */
export default async function Home() {
  const [t, tProject, tMeta, locale] = await Promise.all([getTranslations("Home"), getTranslations("Project"), getTranslations("Metadata"), currentLocale()]);
  const selfServe = plans.filter((plan) => plan.selfServe);
  const done = DEMO.reduce((n, e) => n + e.done, 0);
  const failed = DEMO.reduce((n, e) => n + e.failed, 0);
  const total = DEMO.reduce((n, e) => n + e.total, 0);
  const progress = tProject("scanProgress", { done, total, failed });
  const faq = FAQ.map((i) => ({ q: t(`faq.q${i}`), a: t(`faq.a${i}`) }));

  return (
    <>
      <SiteHeader />

      <main id="main" className={`flex-1 ${ui.paper}`}>
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: homeJsonLd(locale, tMeta("description"), faq) }} />
        <section aria-labelledby="hero-title" className="mx-auto grid max-w-6xl items-center gap-12 px-4 py-14 sm:px-6 lg:grid-cols-[1.1fr_1fr] lg:py-20">
          <div className="flex flex-col gap-6">
            <p className={`${ui.chip} self-start`}>{t("beta", { count: selfServe.length })}</p>
            <h1 id="hero-title" className="font-display text-5xl leading-[0.95] font-bold text-balance uppercase sm:text-6xl lg:text-[64px] xl:text-7xl">
              {t("headline")} <span className="text-you">{t("headlineAccent")}</span>
            </h1>
            <p className="max-w-[34em] text-lg text-fg-2">{t("lede")}</p>
            {/* Until the free check exists (FR-FREE), the field leads to sign-in. */}
            <form action={`/${locale}/signin`} className="flex max-w-lg flex-col overflow-hidden rounded-md border border-line-2 bg-panel focus-within:border-you sm:flex-row">
              <label htmlFor="hero-domain" className="sr-only">
                {t("domainLabel")}
              </label>
              <input
                id="hero-domain"
                name="domain"
                inputMode="url"
                autoComplete="url"
                spellCheck={false}
                placeholder={t("domainPlaceholder")}
                className="min-w-0 flex-1 bg-transparent px-4 py-3 font-data text-fg placeholder:text-fg-3 focus-visible:outline-none"
              />
              <button type="submit" className={`${ui.buttonPrimary} rounded-none py-3 text-base`}>
                {t("check")}
              </button>
            </form>
            <p className="text-sm text-fg-3">
              <Suspense fallback={<span className="invisible">{t("haveAccount")} {t("cta")}</span>}>
                <AccountLink className={`font-semibold text-fg ${ui.link}`} withLead />
              </Suspense>
            </p>
          </div>

          <figure className="flex flex-col items-center gap-4">
            <HeroRadar engines={DEMO} label={t("radarLabel", { progress })} />
            <figcaption className="flex flex-col items-center gap-2 text-center text-sm text-fg-3">
              <span className="font-data text-fg-2">{progress}</span>
              <span className="flex flex-wrap justify-center gap-x-4 gap-y-1">
                <span className="inline-flex items-center gap-1.5">
                  <i className="size-2.5 rounded-full bg-you" aria-hidden="true" />
                  {tProject("live.legendDone")}
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <i className="size-2.5 rounded-full border-[1.5px] border-bad" aria-hidden="true" />
                  {tProject("live.legendFailed")}
                </span>
                <span>{t("demo")}</span>
              </span>
            </figcaption>
          </figure>
        </section>

        <LiveAnswer
          engine={DEMO[0]?.label ?? "ChatGPT"}
          cited={DEMO_CITED}
          labels={{
            title: t("answerTitle"),
            lede: t("answerLede"),
            question: t("answerQuestion"),
            answer: t("answerText"),
            cited: t("answerCited"),
            demo: t("demo"),
            replay: t("answerReplay"),
            brand: t("answerBrand"),
          }}
        />
        <Ticker label={t("tickerLabel")} pause={t("tickerPause")} items={tickerItems(locale)} />
        <Statement id="statement" text={t("statement")} />
        <ScoreDemo
          data={SCORE_DEMO}
          locale={locale}
          labels={{
            title: t("scoreTitle"),
            lede: t("scoreLede"),
            score: t("scoreLabel"),
            range: t("scoreRange", { low: SCORE_DEMO.low, high: SCORE_DEMO.high }),
            demo: t("demo"),
            engines: t("scoreEngines"),
          }}
        />
        <ScanBand
          id="scan-title"
          title={t("scanTitle")}
          steps={SCAN_STEPS.map((step) => ({ title: t(`scan.${step}.title`), body: t(`scan.${step}.body`) }))}
        />

        <section aria-labelledby="faq-title" className="mx-auto max-w-3xl px-4 pb-16 sm:px-6">
          <h2 id="faq-title" className={`${ui.h2} mb-4`}>
            {t("faqTitle")}
          </h2>
          <div className="border-t border-line-2">
            {faq.map((item) => (
              <Disclosure key={item.q} summary={item.q}>
                {item.a}
              </Disclosure>
            ))}
          </div>
        </section>
      </main>
      <SiteFooter />
    </>
  );
}
