import { getTranslations } from "next-intl/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { rssXml } from "@/lib/blog/feeds";
import { siteUrl } from "@/lib/site";

export function generateStaticParams() {
  return routing.locales.map((locale) => ({ locale }));
}

/** RSS 2.0 feed per locale (specs/blog REQ-6), prerendered at build. */
export async function GET(_request: Request, { params }: RouteContext<"/[locale]/blog/rss.xml">) {
  const { locale } = await params;
  if (!isAppLocale(locale)) return new Response("Not found", { status: 404 });
  const t = await getTranslations({ locale, namespace: "Blog" });
  const body = rssXml(locale, siteUrl(), { title: t("metaTitle"), description: t("intro") });
  return new Response(body, { headers: { "Content-Type": "application/rss+xml; charset=utf-8" } });
}
