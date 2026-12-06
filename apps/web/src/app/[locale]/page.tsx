import { plans } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { PostCard } from "@/components/blog/post-card";
import { HeroRadar } from "@/components/hero-radar";
import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import { routing } from "@/i18n/routing";
import { postsFor } from "@/lib/blog/posts";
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

/** JSON-LD Organization + WebSite + SoftwareApplication with the self-serve prices from plans.json (NFR-09, FR-BIL-03). */
function homeJsonLd(locale: string, description: string): string {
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
  ]);
}

/** Demo scan for the hero radar; labelled as demo data on the page. Engine names are product names. */
const DEMO: RadarEngine[] = [
  { label: "ChatGPT", done: 18, failed: 0, total: 24 },
  { label: "Gemini", done: 15, failed: 1, total: 24 },
  { label: "Claude", done: 13, failed: 0, total: 24 },
];

/** Landing (specs/web-design T8): headline, domain field and the live answer radar on demo data. */
export default async function Home() {
  const [t, tProject, tMeta, locale] = await Promise.all([getTranslations("Home"), getTranslations("Project"), getTranslations("Metadata"), currentLocale()]);
  const selfServe = plans.filter((plan) => plan.selfServe);
  const done = DEMO.reduce((n, e) => n + e.done, 0);
  const failed = DEMO.reduce((n, e) => n + e.failed, 0);
  const total = DEMO.reduce((n, e) => n + e.total, 0);
  const progress = tProject("scanProgress", { done, total, failed });
  const latest = postsFor(locale).slice(0, 3);

  return (
    <>
      <SiteHeader />

      <main id="main" className={`flex-1 ${ui.paper}`}>
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: homeJsonLd(locale, tMeta("description")) }} />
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
              {t("haveAccount")}{" "}
              <Link href="/signin" className={`font-semibold text-fg ${ui.link}`}>
                {t("cta")}
              </Link>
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

        {latest.length > 0 && (
          <section aria-labelledby="from-blog" className="border-t border-line">
            <div className="mx-auto flex max-w-6xl flex-col gap-6 px-4 py-14 sm:px-6">
              <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
                <div className="flex max-w-2xl flex-col gap-1">
                  <h2 id="from-blog" className={ui.h2}>
                    {t("fromBlog")}
                  </h2>
                  <p className={ui.muted}>{t("fromBlogIntro")}</p>
                </div>
                <nav aria-labelledby="from-blog" className="flex flex-wrap gap-x-5 gap-y-2 text-sm font-semibold text-fg-2">
                  <Link href="/blog" className={`text-you ${ui.link}`}>
                    {t("allPosts")}
                  </Link>
                  <Link href="/glossary" className={ui.link}>
                    {t("glossaryLink")}
                  </Link>
                  <Link href="/compare" className={ui.link}>
                    {t("compareLink")}
                  </Link>
                </nav>
              </div>
              <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                {latest.map((post) => (
                  <li key={post.id} className="flex">
                    <PostCard post={post} />
                  </li>
                ))}
              </ul>
            </div>
          </section>
        )}
      </main>
      <SiteFooter />
    </>
  );
}
