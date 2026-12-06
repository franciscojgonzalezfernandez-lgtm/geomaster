import { getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { PostCard } from "@/components/blog/post-card";
import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { CLUSTERS, postsFor } from "@/lib/blog/posts";
import { currentLocale } from "@/lib/locale";
import { openGraphBase } from "@/lib/seo";

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale] = await Promise.all([getTranslations("Blog"), currentLocale()]);
  return {
    title: t("metaTitle"),
    description: t("intro"),
    alternates: { ...localeAlternates(locale, "/blog"), types: { "application/rss+xml": `/${locale}/blog/rss.xml` } },
    // A page-level openGraph drops the inherited file image, so it names the locale's share image.
    openGraph: { ...openGraphBase(locale), type: "website", title: t("metaTitle"), description: t("intro"), url: `/${locale}/blog`, images: `/${locale}/opengraph-image` },
  };
}

/** Blog index (specs/blog REQ-1): newest post featured, then one section per cluster that has posts. */
export default async function BlogIndex() {
  const [t, locale] = await Promise.all([getTranslations("Blog"), currentLocale()]);
  const posts = postsFor(locale);
  const [latest, ...rest] = posts;
  const sections = CLUSTERS.map((cluster) => ({ cluster, posts: rest.filter((p) => p.cluster === cluster) })).filter((s) => s.posts.length > 0);

  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <div className="mx-auto flex max-w-6xl flex-col gap-12 px-4 py-14 sm:px-6">
          <header className="flex max-w-3xl flex-col gap-4">
            <h1 className="font-display text-5xl leading-[0.95] font-bold uppercase sm:text-6xl">{t("title")}</h1>
            <p className="text-lg text-fg-2">{t("intro")}</p>
          </header>

          {latest && (
            <section aria-labelledby="latest" className="flex flex-col gap-3">
              <p id="latest" className={ui.chip + " self-start"}>
                {t("latest")}
              </p>
              <PostCard post={latest} featured />
            </section>
          )}

          {sections.map(({ cluster, posts: items }) => (
            <section key={cluster} aria-labelledby={`cluster-${cluster}`} className="flex flex-col gap-4">
              <div className="flex flex-col gap-1">
                <h2 id={`cluster-${cluster}`} className={ui.h2}>
                  {t(`clusters.${cluster}.title`)}
                </h2>
                <p className={ui.muted}>{t(`clusters.${cluster}.description`)}</p>
              </div>
              <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                {items.map((post) => (
                  <li key={post.id} className="flex">
                    <PostCard post={post} />
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </div>
      </main>
      <SiteFooter />
    </>
  );
}
