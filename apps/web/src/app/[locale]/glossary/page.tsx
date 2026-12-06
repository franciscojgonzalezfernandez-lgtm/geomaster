import { getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import type { AppLocale } from "@/i18n/routing";
import { postsFor } from "@/lib/blog/posts";
import { termsFor, type LocalizedTerm } from "@/lib/glossary/terms";
import { currentLocale } from "@/lib/locale";
import { jsonLd as toJsonLd, openGraphBase } from "@/lib/seo";
import { siteUrl } from "@/lib/site";

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale] = await Promise.all([getTranslations("Glossary"), currentLocale()]);
  return {
    title: t("metaTitle"),
    description: t("intro"),
    alternates: localeAlternates(locale, "/glossary"),
    openGraph: { ...openGraphBase(locale), type: "website", title: t("metaTitle"), description: t("intro"), url: `/${locale}/glossary`, images: `/${locale}/opengraph-image` },
  };
}

/** JSON-LD DefinedTermSet with one DefinedTerm per entry, plus a BreadcrumbList (specs/blog REQ-12). */
function jsonLd(locale: AppLocale, terms: LocalizedTerm[], name: string, description: string): string {
  const base = siteUrl();
  const url = `${base}/${locale}/glossary`;
  const set = `${url}#terms`;
  return toJsonLd([
    {
      "@type": "DefinedTermSet",
      "@id": set,
      name,
      description,
      url,
      inLanguage: locale,
      hasDefinedTerm: terms.map((term) => ({
        "@type": "DefinedTerm",
        "@id": `${url}#${term.id}`,
        name: term.term,
        description: term.definition,
        url: `${url}#${term.id}`,
        inDefinedTermSet: set,
      })),
    },
    {
      "@type": "BreadcrumbList",
      itemListElement: [
        { "@type": "ListItem", position: 1, name: "GEOMASTER", item: `${base}/${locale}` },
        { "@type": "ListItem", position: 2, name, item: url },
      ],
    },
  ]);
}

/** GEO glossary (specs/blog REQ-12): terms sorted per locale, each with an anchor and a link to the post that explains it. */
export default async function GlossaryPage() {
  const [t, locale] = await Promise.all([getTranslations("Glossary"), currentLocale()]);
  const terms = termsFor(locale);
  const posts = new Map(postsFor(locale).map((p) => [p.id, p]));

  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd(locale, terms, t("title"), t("intro")) }} />
        <div className="mx-auto flex max-w-3xl flex-col gap-10 px-4 py-14 sm:px-6">
          <header className="flex flex-col gap-4">
            <h1 className="font-display text-5xl leading-[0.95] font-bold uppercase sm:text-6xl">{t("title")}</h1>
            <p className="text-lg text-fg-2">{t("intro")}</p>
            <p className="font-data text-xs text-fg-3">{t("count", { count: terms.length })}</p>
          </header>

          <nav aria-label={t("jump")}>
            <ul className="flex flex-wrap gap-2">
              {terms.map((term) => (
                <li key={term.id}>
                  <a href={`#${term.id}`} className={`${ui.chip} hover:border-you hover:text-fg ${ui.link}`}>
                    {term.term}
                  </a>
                </li>
              ))}
            </ul>
          </nav>

          <dl className="flex flex-col divide-y divide-line border-y border-line">
            {terms.map((term) => {
              const post = term.post ? posts.get(term.post) : undefined;
              return (
                <div key={term.id} id={term.id} className="flex scroll-mt-20 flex-col gap-2 py-6">
                  <dt className="font-display text-2xl font-bold text-fg">
                    <dfn className="not-italic">{term.term}</dfn>
                  </dt>
                  <dd className="text-fg-2">{term.definition}</dd>
                  {post && (
                    <dd className="text-sm">
                      <a href={`/${locale}/blog/${post.slug}`} className={`font-semibold text-you ${ui.link}`}>
                        {t("readMore", { title: post.title })}
                      </a>
                    </dd>
                  )}
                </div>
              );
            })}
          </dl>
        </div>
      </main>
      <SiteFooter />
    </>
  );
}
