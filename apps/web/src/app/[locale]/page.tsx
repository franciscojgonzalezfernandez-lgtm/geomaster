import { plans } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import type { Metadata } from "next";

import { HeroRadar } from "@/components/hero-radar";
import { LocaleSwitcher } from "@/components/locale-switcher";
import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { ThemeToggle } from "@/components/ui/theme-toggle";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import { currentLocale } from "@/lib/locale";

import type { RadarEngine } from "@/lib/radar";

export async function generateMetadata(): Promise<Metadata> {
  return { alternates: localeAlternates(await currentLocale()) };
}

/** Demo scan for the hero radar; labelled as demo data on the page. Engine names are product names. */
const DEMO: RadarEngine[] = [
  { label: "ChatGPT", done: 18, failed: 0, total: 24 },
  { label: "Gemini", done: 15, failed: 1, total: 24 },
  { label: "Claude", done: 13, failed: 0, total: 24 },
];

/** Landing (specs/web-design T8): headline, domain field and the live answer radar on demo data. */
export default async function Home() {
  const [t, tProject, locale] = await Promise.all([getTranslations("Home"), getTranslations("Project"), currentLocale()]);
  const selfServe = plans.filter((plan) => plan.selfServe);
  const done = DEMO.reduce((n, e) => n + e.done, 0);
  const failed = DEMO.reduce((n, e) => n + e.failed, 0);
  const total = DEMO.reduce((n, e) => n + e.total, 0);
  const progress = tProject("scanProgress", { done, total, failed });

  return (
    <>
      <header className="border-b border-line">
        <div className="mx-auto flex h-16 max-w-6xl items-center gap-3 px-4 sm:px-6">
          <Logo />
          <div className="ml-auto flex items-center gap-1.5 sm:gap-3">
            <ThemeToggle />
            <Suspense fallback={<span className="w-24" aria-hidden />}>
              <LocaleSwitcher />
            </Suspense>
            {/* The hero repeats sign-in below the field, so narrow screens keep the bar to one row. */}
            <span className="hidden sm:block">
              <Link href="/signin" className={ui.buttonSecondary}>
                {t("cta")}
              </Link>
            </span>
          </div>
        </div>
      </header>

      <main id="main" className={`flex-1 ${ui.paper}`}>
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
      </main>
    </>
  );
}
