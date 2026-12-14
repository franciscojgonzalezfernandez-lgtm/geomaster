import { notFound } from "next/navigation";
import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import { routing } from "@/i18n/routing";
import { isLegalPage, LEGAL_PAGES, LEGAL_UPDATED, type LegalPage } from "@/lib/legal";
import { currentLocale } from "@/lib/locale";
import { openGraphBase } from "@/lib/seo";

export function generateStaticParams() {
  return routing.locales.flatMap((locale) => LEGAL_PAGES.map((page) => ({ locale, page })));
}

async function load(params: Promise<{ page: string }>): Promise<LegalPage> {
  const { page } = await params;
  if (!isLegalPage(page)) notFound();
  return page;
}

export async function generateMetadata({ params }: PageProps<"/[locale]/legal/[page]">): Promise<Metadata> {
  const [page, t, locale] = await Promise.all([load(params), getTranslations("Legal"), currentLocale()]);
  const title = t(`pages.${page}.title`);
  const description = t(`pages.${page}.description`);
  return {
    title,
    description,
    alternates: localeAlternates(locale, `/legal/${page}`),
    openGraph: { ...openGraphBase(locale), type: "website", title, description, url: `/${locale}/legal/${page}` },
  };
}

/** Terms, privacy policy, Impressum and cancellation policy (specs/billing T9, REQ-25). */
export default async function LegalPageView({ params }: PageProps<"/[locale]/legal/[page]">) {
  const [page, t, format, locale] = await Promise.all([load(params), getTranslations("Legal"), getFormatter(), currentLocale()]);
  const { default: Content } = await import(`@content/legal/${locale}/${page}.mdx`);
  const updated = format.dateTime(new Date(LEGAL_UPDATED), { dateStyle: "long", timeZone: "UTC" });

  return (
    <>
      <SiteHeader />
      <main id="main" className="flex-1">
        <article className="mx-auto flex max-w-3xl flex-col gap-6 px-4 py-12 sm:px-6">
          <header className="flex flex-col gap-3">
            <h1 className="font-display text-4xl leading-[1.05] font-bold text-balance sm:text-5xl">{t(`pages.${page}.title`)}</h1>
            <p className="font-data text-xs text-fg-3">
              <time dateTime={LEGAL_UPDATED}>{t("updated", { date: updated })}</time>
            </p>
          </header>
          <div className="flex flex-col gap-5">
            <Content />
          </div>
          <nav aria-label={t("label")} className="flex flex-wrap gap-x-5 gap-y-2 border-t border-line pt-6 text-sm font-semibold text-fg-2">
            {LEGAL_PAGES.filter((other) => other !== page).map((other) => (
              <Link key={other} href={`/legal/${other}`} className={ui.link}>
                {t(`pages.${other}.title`)}
              </Link>
            ))}
          </nav>
        </article>
      </main>
      <SiteFooter />
    </>
  );
}
