import { notFound } from "next/navigation";
import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import type { AppLocale } from "@/i18n/routing";
import { compareSlug, findTool, GEOMASTER, ROWS, text, TOOLS, type Tool } from "@/lib/compare/tools";
import { currentLocale } from "@/lib/locale";
import { jsonLd as toJsonLd, openGraphBase, organization, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";

export function generateStaticParams() {
  return TOOLS.map((tool) => ({ slug: compareSlug(tool) }));
}

async function load(params: Promise<{ slug: string }>): Promise<{ tool: Tool; locale: AppLocale }> {
  const [{ slug }, locale] = await Promise.all([params, currentLocale()]);
  // Cache Components renders unknown params on request, so reject them here.
  const tool = findTool(slug);
  if (!tool) notFound();
  return { tool, locale };
}

export async function generateMetadata({ params }: PageProps<"/[locale]/compare/[slug]">): Promise<Metadata> {
  const [{ tool, locale }, t, format] = await Promise.all([load(params), getTranslations("Compare"), getFormatter()]);
  const title = t("pageTitle", { tool: tool.name });
  const description = t("pageDescription", { tool: tool.name, date: format.dateTime(new Date(tool.checked), { dateStyle: "long", timeZone: "UTC" }) });
  const path = `/compare/${compareSlug(tool)}`;
  return {
    title,
    description,
    alternates: localeAlternates(locale, path),
    openGraph: { ...openGraphBase(locale), type: "article", title, description, url: `/${locale}${path}`, modifiedTime: tool.checked, images: `/${locale}/opengraph-image` },
  };
}

/** JSON-LD Article about both products, dated by the check, plus a BreadcrumbList. */
function jsonLd(tool: Tool, locale: AppLocale, title: string, description: string, indexName: string): string {
  const base = siteUrl();
  const url = `${base}/${locale}/compare/${compareSlug(tool)}`;
  const org = organization(base);
  return toJsonLd([
    {
      "@type": "Article",
      headline: title,
      description,
      inLanguage: locale,
      datePublished: tool.checked,
      dateModified: tool.checked,
      url,
      mainEntityOfPage: url,
      author: org,
      publisher: org,
      about: [
        { "@type": "SoftwareApplication", name: SITE_NAME, url: base, applicationCategory: "BusinessApplication" },
        { "@type": "SoftwareApplication", name: tool.name, url: tool.url, applicationCategory: "BusinessApplication" },
      ],
      citation: tool.sources.map((s) => s.url),
    },
    {
      "@type": "BreadcrumbList",
      itemListElement: [
        { "@type": "ListItem", position: 1, name: SITE_NAME, item: `${base}/${locale}` },
        { "@type": "ListItem", position: 2, name: indexName, item: `${base}/${locale}/compare` },
        { "@type": "ListItem", position: 3, name: title, item: url },
      ],
    },
  ]);
}

/** GEOMASTER vs a named tool (specs/blog REQ-13): summary, dated fact table, sources and disclosure. */
export default async function ComparePage({ params }: PageProps<"/[locale]/compare/[slug]">) {
  const [{ tool, locale }, t, tBlog, format] = await Promise.all([load(params), getTranslations("Compare"), getTranslations("Blog"), getFormatter()]);
  const date = format.dateTime(new Date(tool.checked), { dateStyle: "long", timeZone: "UTC" });
  const title = t("pageTitle", { tool: tool.name });
  const others = TOOLS.filter((o) => o.id !== tool.id);

  return (
    <>
      <SiteHeader />
      <main id="main" className="flex-1">
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd(tool, locale, title, t("pageDescription", { tool: tool.name, date }), t("title")) }} />
        <article className="mx-auto flex max-w-4xl flex-col gap-8 px-4 py-12 sm:px-6">
          <nav aria-label={tBlog("breadcrumb")} className="font-data text-xs text-fg-3">
            <Link href="/compare" className={ui.link}>
              {t("title")}
            </Link>
            <span aria-hidden="true"> / </span>
            <span>{tool.name}</span>
          </nav>

          <header className="flex flex-col gap-4">
            <h1 className="font-display text-4xl leading-[1.05] font-bold text-balance sm:text-5xl">{title}</h1>
            <p className="font-data text-xs text-fg-3">
              <time dateTime={tool.checked}>{t("checkedOn", { date })}</time>
            </p>
          </header>

          <section aria-labelledby="in-short" className="rounded-md border border-you/40 bg-panel-2 p-5">
            <h2 id="in-short" className="mb-2 font-data text-xs tracking-wide text-you uppercase">
              {t("inShort")}
            </h2>
            <p className="text-lg leading-relaxed text-fg">{tool.summary[locale]}</p>
          </section>

          <div className="overflow-x-auto rounded-md border border-line" tabIndex={0} role="region" aria-label={title}>
            <table className="w-full min-w-[40rem] border-collapse text-left text-sm">
              <caption className="sr-only">{title}</caption>
              <thead className="bg-panel-2 font-data text-xs tracking-wide text-fg-3 uppercase">
                <tr>
                  <th scope="col" className="w-1/5 p-3 font-normal">
                    {t("feature")}
                  </th>
                  <th scope="col" className="w-2/5 p-3 font-semibold text-you">
                    {SITE_NAME}
                  </th>
                  <th scope="col" className="w-2/5 p-3 font-semibold text-fg">
                    {tool.name}
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {ROWS.map((row) => (
                  <tr key={row} className="align-top">
                    <th scope="row" className="p-3 font-semibold text-fg">
                      {t(`rows.${row}`)}
                    </th>
                    <td className="p-3 text-fg-2">{text(GEOMASTER[row], locale)}</td>
                    <td className="p-3 text-fg-2">{text(tool.facts[row], locale)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <p className="text-sm text-fg-2">{t("checked", { tool: tool.name, date })}</p>

          <section aria-labelledby="sources" className="flex flex-col gap-2">
            <h2 id="sources" className={ui.h2}>
              {t("sources")}
            </h2>
            <ul className="flex list-disc flex-col gap-1 pl-5 text-sm text-fg-2">
              {tool.sources.map((s) => (
                <li key={s.url}>
                  <a href={s.url} rel="noopener" className={`text-you ${ui.link}`}>
                    {s.label}
                  </a>{" "}
                  <span className="text-fg-3">({t("checkedOn", { date })})</span>
                </li>
              ))}
            </ul>
            <p className="text-sm text-fg-3">{t("disclosure")}</p>
          </section>

          <aside aria-labelledby="compare-cta" className={`flex flex-col gap-3 rounded-md border border-line-2 p-6 sm:p-8 ${ui.paper} bg-panel`}>
            <h2 id="compare-cta" className="font-display text-2xl font-bold">
              {tBlog("ctaTitle")}
            </h2>
            <p className="text-fg-2">{tBlog("ctaText")}</p>
            <Link href="/signin" className={`${ui.buttonPrimary} self-start`}>
              {tBlog("ctaButton")}
            </Link>
          </aside>

          <nav aria-labelledby="other-comparisons" className="flex flex-col gap-2">
            <h2 id="other-comparisons" className={ui.h2}>
              {t("others")}
            </h2>
            <ul className="flex flex-wrap gap-2">
              {others.map((o) => (
                <li key={o.id}>
                  <a href={`/${locale}/compare/${compareSlug(o)}`} className={`${ui.chip} hover:border-you hover:text-fg`}>
                    {t("pageTitle", { tool: o.name })}
                  </a>
                </li>
              ))}
            </ul>
          </nav>
        </article>
      </main>
      <SiteFooter />
    </>
  );
}
