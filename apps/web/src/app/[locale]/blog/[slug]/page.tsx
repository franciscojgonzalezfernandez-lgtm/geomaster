import { notFound } from "next/navigation";
import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { Cover } from "@/components/blog/cover";
import { PostCard } from "@/components/blog/post-card";
import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { isAppLocale, routing, type AppLocale } from "@/i18n/routing";
import { findPost, postPaths, postsFor, related, type LocalizedPost } from "@/lib/blog/posts";
import { currentLocale } from "@/lib/locale";
import { jsonLd as toJsonLd, openGraphBase, organization } from "@/lib/seo";
import { siteUrl } from "@/lib/site";
import { freeToolPublished } from "@/lib/free-tool/engines";

export async function generateStaticParams({ params }: { params: { locale: string } }) {
  return isAppLocale(params.locale) ? postsFor(params.locale).map((p) => ({ slug: p.slug })) : [];
}

async function load(params: Promise<{ slug: string }>): Promise<LocalizedPost> {
  const [{ slug }, locale] = await Promise.all([params, currentLocale()]);
  // Cache Components renders unknown params on request, so reject them here (REQ-11).
  const post = findPost(locale, slug);
  if (!post) notFound();
  return post;
}

/** hreflang only for the locales that have this post (REQ-3); x-default prefers EN. */
function alternates(post: LocalizedPost): Metadata["alternates"] {
  const paths = postPaths(post.id);
  const fallback = paths[routing.defaultLocale] ?? paths[post.locale];
  return {
    canonical: paths[post.locale],
    languages: { ...paths, ...(fallback ? { "x-default": fallback } : {}) },
    types: { "application/rss+xml": `/${post.locale}/blog/rss.xml` },
  };
}

export async function generateMetadata({ params }: PageProps<"/[locale]/blog/[slug]">): Promise<Metadata> {
  const post = await load(params);
  return {
    title: post.title,
    description: post.description,
    alternates: alternates(post),
    openGraph: {
      ...openGraphBase(post.locale),
      type: "article",
      title: post.title,
      description: post.description,
      url: `/${post.locale}/blog/${post.slug}`,
      publishedTime: post.published,
      modifiedTime: post.updated ?? post.published,
    },
    twitter: { card: "summary_large_image", title: post.title, description: post.description },
  };
}

/** JSON-LD BlogPosting + BreadcrumbList (REQ-4). `<` is escaped so the JSON cannot close the script tag. */
function jsonLd(post: LocalizedPost, blogName: string): string {
  const base = siteUrl();
  const url = `${base}/${post.locale}/blog/${post.slug}`;
  const org = organization(base);
  const graph = [
    {
      "@type": "BlogPosting",
      headline: post.title,
      description: post.description,
      abstract: post.answer,
      inLanguage: post.locale,
      datePublished: post.published,
      dateModified: post.updated ?? post.published,
      url,
      mainEntityOfPage: url,
      image: `${url}/opengraph-image`,
      author: org,
      publisher: org,
    },
    {
      "@type": "BreadcrumbList",
      itemListElement: [
        { "@type": "ListItem", position: 1, name: "GEOMASTER", item: `${base}/${post.locale}` },
        { "@type": "ListItem", position: 2, name: blogName, item: `${base}/${post.locale}/blog` },
        { "@type": "ListItem", position: 3, name: post.title, item: url },
      ],
    },
  ];
  return toJsonLd(graph);
}

async function Body({ locale, slug }: { locale: AppLocale; slug: string }) {
  const { default: Content } = await import(`@content/blog/${locale}/${slug}.mdx`);
  return <Content />;
}

/** A blog post (specs/blog REQ-2..5). */
export default async function PostPage({ params }: PageProps<"/[locale]/blog/[slug]">) {
  const post = await load(params);
  const [t, format] = await Promise.all([getTranslations("Blog"), getFormatter()]);
  const date = (iso: string) => format.dateTime(new Date(iso), { dateStyle: "long", timeZone: "UTC" });
  const more = related(post);

  return (
    <>
      <SiteHeader localePaths={postPaths(post.id)} />
      <main id="main" className="flex-1">
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd(post, t("title")) }} />
        <article className="mx-auto flex max-w-3xl flex-col gap-6 px-4 py-12 sm:px-6">
          <nav aria-label={t("breadcrumb")} className="font-data text-xs text-fg-3">
            <Link href="/blog" className={ui.link}>
              {t("title")}
            </Link>
            <span aria-hidden="true"> / </span>
            <span>{t(`clusters.${post.cluster}.title`)}</span>
          </nav>

          <header className="flex flex-col gap-4">
            <h1 className="font-display text-4xl leading-[1.05] font-bold text-balance sm:text-5xl">{post.title}</h1>
            <p className="font-data text-xs text-fg-3">
              {t("byline")} · <time dateTime={post.published}>{t("published", { date: date(post.published) })}</time>
              {post.updated && (
                <>
                  {" · "}
                  <time dateTime={post.updated}>{t("updated", { date: date(post.updated) })}</time>
                </>
              )}
            </p>
          </header>

          <Cover id={post.id} className="h-auto w-full rounded-md border border-line" />

          <aside aria-labelledby="quick-answer" className="rounded-md border border-you/40 bg-panel-2 p-5">
            <h2 id="quick-answer" className="mb-2 font-data text-xs tracking-wide text-you uppercase">
              {t("quickAnswer")}
            </h2>
            <p className="text-lg leading-relaxed text-fg">{post.answer}</p>
          </aside>

          <div className="flex flex-col gap-5">
            <Body locale={post.locale} slug={post.slug} />
          </div>

          <aside aria-labelledby="post-cta" className={`mt-6 flex flex-col gap-3 rounded-md border border-line-2 p-6 sm:p-8 ${ui.paper} bg-panel`}>
            <h2 id="post-cta" className="font-display text-2xl font-bold">
              {t("ctaTitle")}
            </h2>
            <p className="text-fg-2">{t("ctaText")}</p>
            <div className="flex flex-wrap gap-3">
              <Link href="/signin" className={ui.buttonPrimary}>
                {t("ctaButton")}
              </Link>
              {freeToolPublished() && (
                <Link href="/check/chatgpt" className={ui.buttonSecondary}>
                  {t("ctaCheck")}
                </Link>
              )}
            </div>
          </aside>
        </article>

        {more.length > 0 && (
          <section aria-labelledby="keep-reading" className="border-t border-line">
            <div className="mx-auto flex max-w-6xl flex-col gap-4 px-4 py-12 sm:px-6">
              <h2 id="keep-reading" className={ui.h2}>
                {t("keepReading")}
              </h2>
              <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                {more.map((p) => (
                  <li key={p.id} className="flex">
                    <PostCard post={p} />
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
