import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { compareSlug, TOOLS } from "@/lib/compare/tools";
import { currentLocale } from "@/lib/locale";
import { openGraphBase } from "@/lib/seo";

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale] = await Promise.all([getTranslations("Compare"), currentLocale()]);
  return {
    title: t("metaTitle"),
    description: t("intro"),
    alternates: localeAlternates(locale, "/compare"),
    openGraph: { ...openGraphBase(locale), type: "website", title: t("metaTitle"), description: t("intro"), url: `/${locale}/compare`, images: `/${locale}/opengraph-image` },
  };
}

/** Index of comparison pages (specs/blog REQ-13). */
export default async function CompareIndex() {
  const [t, locale, format] = await Promise.all([getTranslations("Compare"), currentLocale(), getFormatter()]);
  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <div className="mx-auto flex max-w-4xl flex-col gap-10 px-4 py-14 sm:px-6">
          <header className="flex flex-col gap-4">
            <h1 className="font-display text-5xl leading-[0.95] font-bold uppercase sm:text-6xl">{t("title")}</h1>
            <p className="text-lg text-fg-2">{t("intro")}</p>
          </header>
          <ul className="grid gap-4 sm:grid-cols-2">
            {TOOLS.map((tool) => (
              <li key={tool.id} className="relative flex flex-col gap-2 rounded-md border border-line bg-panel p-5 transition-colors hover:border-you">
                <h2 className="font-display text-2xl font-bold">
                  <a href={`/${locale}/compare/${compareSlug(tool)}`} className="after:absolute after:inset-0 focus-visible:outline-none">
                    {t("pageTitle", { tool: tool.name })}
                  </a>
                </h2>
                <p className="text-sm text-fg-2">{tool.summary[locale]}</p>
                <p className="mt-auto font-data text-xs text-fg-3"><time dateTime={tool.checked}>{t("checkedOn", { date: format.dateTime(new Date(tool.checked), { dateStyle: "long", timeZone: "UTC" }) })}</time></p>
              </li>
            ))}
          </ul>
        </div>
      </main>
      <SiteFooter />
    </>
  );
}
