import type { Metadata, Viewport } from "next";
import { Azeret_Mono, Barlow, Saira_Condensed } from "next/font/google";
import { notFound } from "next/navigation";
import { locale as rootLocale } from "next/root-params";
import { NextIntlClientProvider } from "next-intl";
import { getTranslations } from "next-intl/server";

import { isAppLocale, routing } from "@/i18n/routing";
import { currentLocale } from "@/lib/locale";
import { openGraphBase, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";
import { themeInitScript } from "@/lib/theme";

import "../globals.css";

// Direction "Prognose" (specs/web-design REQ-5): self-hosted at build. `subsets` only picks what is
// preloaded; DE, FR and ES accents are in "latin", and "latin-ext" still loads on demand.
const display = Saira_Condensed({ variable: "--font-saira-condensed", subsets: ["latin"], weight: ["600", "700"] });
const body = Barlow({ variable: "--font-barlow", subsets: ["latin"], weight: ["400", "500", "600", "700"] });
const data = Azeret_Mono({ variable: "--font-azeret-mono", subsets: ["latin"] });

export function generateStaticParams() {
  return routing.locales.map((locale) => ({ locale }));
}

export async function generateMetadata(): Promise<Metadata> {
  const [t, locale] = await Promise.all([getTranslations("Metadata"), currentLocale()]);
  return {
    // Page titles get the brand suffix; the landing keeps the full default.
    title: { default: t("title"), template: `%s · ${SITE_NAME}` },
    description: t("description"),
    applicationName: SITE_NAME,
    // Absolute canonical, hreflang and Open Graph URLs need the public origin.
    metadataBase: new URL(siteUrl()),
    openGraph: { ...openGraphBase(locale), type: "website", title: t("title"), description: t("description") },
    twitter: { card: "summary_large_image" },
    formatDetection: { telephone: false, address: false, email: false },
  };
}

/** Browser chrome follows the page theme tokens (packages/ui/tokens.css). */
export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#eef4f6" },
    { media: "(prefers-color-scheme: dark)", color: "#06131a" },
  ],
};

export default async function LocaleLayout({ children }: LayoutProps<"/[locale]">) {
  const locale = await rootLocale();
  if (!isAppLocale(locale)) notFound();
  return (
    <html lang={locale} className={`${display.variable} ${body.variable} ${data.variable} h-full antialiased`}
      // The head script may set data-theme before hydration (REQ-2).
      suppressHydrationWarning
    >
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeInitScript }} />
      </head>
      <body className="flex min-h-full flex-col">
        <NextIntlClientProvider>{children}</NextIntlClientProvider>
      </body>
    </html>
  );
}
