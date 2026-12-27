import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { Disclosure } from "@/components/ui/disclosure";
import { ui } from "@/components/ui/styles";
import { localeAlternates } from "@/i18n/alternates";
import { Link } from "@/i18n/navigation";
import type { AppLocale } from "@/i18n/routing";
import { CHECK_COUNTRIES, CHECK_ENGINES, findCheckEngine, freeToolPublished, type CheckEngine } from "@/lib/free-tool/engines";
import { currentLocale } from "@/lib/locale";
import { jsonLd as toJsonLd, openGraphBase, organization, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";

import { startCheck } from "../actions";
import { CheckForm } from "./check-form";

/** The action started here waits for the check after its response, to email the result (REQ-15). */
export const maxDuration = 150;

const STEPS = ["question", "ask", "answer"] as const;
const FAQ = ["sample", "app", "email"] as const;

export function generateStaticParams() {
  return CHECK_ENGINES.map(({ slug }) => ({ engine: slug }));
}

async function load(params: Promise<{ engine: string }>): Promise<{ engine: CheckEngine; locale: AppLocale }> {
  const [{ engine: slug }, locale] = await Promise.all([params, currentLocale()]);
  const engine = findCheckEngine(slug);
  if (!engine || !freeToolPublished()) notFound();
  return { engine, locale };
}

export async function generateMetadata({ params }: PageProps<"/[locale]/check/[engine]">): Promise<Metadata> {
  const { engine, locale } = await load(params);
  const t = await getTranslations("FreeTool");
  const title = t("title", { engine: engine.name });
  const description = t("description", { engine: engine.name });
  const path = `/check/${engine.slug}`;
  return {
    title,
    description,
    alternates: localeAlternates(locale, path),
    openGraph: { ...openGraphBase(locale), type: "website", title, description, url: `/${locale}${path}`, images: `/${locale}/opengraph-image` },
  };
}

/** JSON-LD: the tool as a free WebApplication, its questions and the breadcrumb (REQ-1). */
function jsonLd(engine: CheckEngine, locale: AppLocale, title: string, description: string, faq: { q: string; a: string }[]): string {
  const base = siteUrl();
  const url = `${base}/${locale}/check/${engine.slug}`;
  const org = organization(base);
  return toJsonLd([
    org,
    {
      "@type": "WebApplication",
      name: title,
      description,
      url,
      inLanguage: locale,
      applicationCategory: "BusinessApplication",
      operatingSystem: "Web",
      offers: { "@type": "Offer", price: 0, priceCurrency: "CHF" },
      publisher: { "@id": org["@id"] },
    },
    { "@type": "FAQPage", inLanguage: locale, mainEntity: faq.map(({ q, a }) => ({ "@type": "Question", name: q, acceptedAnswer: { "@type": "Answer", text: a } })) },
    {
      "@type": "BreadcrumbList",
      itemListElement: [
        { "@type": "ListItem", position: 1, name: SITE_NAME, item: `${base}/${locale}` },
        { "@type": "ListItem", position: 2, name: title, item: url },
      ],
    },
  ]);
}

/** "Does ChatGPT / Gemini / Claude name my business?" (specs/free-tool REQ-1..REQ-3, REQ-7). */
export default async function CheckPage({ params }: PageProps<"/[locale]/check/[engine]">) {
  const { engine, locale } = await load(params);
  const t = await getTranslations("FreeTool");
  const name = engine.name;
  const title = t("title", { engine: name });
  const regions = new Intl.DisplayNames([locale], { type: "region" });
  const faq = FAQ.map((key) => ({ q: t(`faq.${key}.q`, { engine: name }), a: t(`faq.${key}.a`, { engine: name }) }));

  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: jsonLd(engine, locale, title, t("description", { engine: name }), faq) }} />
        <section aria-labelledby="check-title" className="mx-auto grid max-w-6xl items-center gap-10 px-4 py-12 sm:px-6 lg:grid-cols-[1.15fr_1fr] lg:py-20">
          <div className="flex flex-col gap-5">
            <p className={`${ui.chip} self-start`}>{t("chip")}</p>
            <h1 id="check-title" className="font-display text-4xl leading-none font-bold text-balance uppercase sm:text-6xl">
              {title}
            </h1>
            <p className="max-w-[34em] text-lg text-fg-2">{t("lede", { engine: name })}</p>
          </div>
          <CheckForm engine={name} countries={CHECK_COUNTRIES.map((code) => ({ code, name: regions.of(code) ?? code }))} action={startCheck.bind(null, locale, engine.slug)} />
        </section>

        <div className="mx-auto flex max-w-4xl flex-col gap-14 px-4 pb-16 sm:px-6">
          <section aria-labelledby="check-steps" className="flex flex-col gap-5">
            <h2 id="check-steps" className="font-display text-3xl font-bold">
              {t("stepsTitle")}
            </h2>
            <ol className="flex flex-col divide-y divide-line-2 border-y border-line-2">
              {STEPS.map((step, i) => (
                <li key={step} className="grid gap-x-6 gap-y-1 py-4 sm:grid-cols-[2rem_14rem_1fr]">
                  <span aria-hidden="true" className="font-data text-sm text-you">
                    {i + 1}
                  </span>
                  <h3 className="font-semibold text-fg">{t(`steps.${step}.title`, { engine: name })}</h3>
                  <p className="text-fg-2">{t(`steps.${step}.body`, { engine: name })}</p>
                </li>
              ))}
            </ol>
          </section>

          <section aria-labelledby="check-sources" className="flex flex-col gap-3">
            <h2 id="check-sources" className="font-display text-3xl font-bold text-balance">
              {t("sourcesTitle", { engine: name })}
            </h2>
            <p className="max-w-[65ch] text-lg text-fg-2">{t(`sources.${engine.slug}`)}</p>
          </section>

          <section aria-labelledby="check-sample" className="flex flex-col gap-3 rounded-md border border-you/40 bg-panel p-6 sm:p-8">
            <h2 id="check-sample" className="font-display text-2xl font-bold text-balance">
              {t("sampleTitle")}
            </h2>
            <p className="max-w-[65ch] text-fg-2">{t("sampleBody")}</p>
            <Link href="/signin" className={`${ui.buttonSecondary} self-start`}>
              {t("sampleCta")}
            </Link>
          </section>

          <section aria-labelledby="check-faq" className="flex flex-col gap-3">
            <h2 id="check-faq" className="font-display text-3xl font-bold">
              {t("faqTitle")}
            </h2>
            <div className="border-t border-line-2">
              {faq.map(({ q, a }) => (
                <Disclosure key={q} summary={q}>
                  <p className="max-w-[65ch]">{a}</p>
                </Disclosure>
              ))}
            </div>
          </section>

          <nav aria-labelledby="check-others" className="flex flex-col gap-3">
            <h2 id="check-others" className={ui.h2}>
              {t("othersTitle")}
            </h2>
            <ul className="flex flex-wrap gap-2">
              {CHECK_ENGINES.filter((e) => e.slug !== engine.slug).map((e) => (
                <li key={e.slug}>
                  <Link href={`/check/${e.slug}`} className={`${ui.chip} inline-block py-1.5 hover:border-you hover:text-fg`}>
                    {t("title", { engine: e.name })}
                  </Link>
                </li>
              ))}
            </ul>
          </nav>
        </div>
      </main>
      <SiteFooter />
    </>
  );
}
