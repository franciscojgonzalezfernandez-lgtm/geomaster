import type { Metadata, Viewport } from "next";
import { Azeret_Mono, Barlow, Saira_Condensed } from "next/font/google";
import { notFound } from "next/navigation";
import { locale as rootLocale } from "next/root-params";
import { getTranslations } from "next-intl/server";

import { ClientMessages } from "@/i18n/client-messages";
import { isAppLocale, routing } from "@/i18n/routing";
import { currentLocale } from "@/lib/locale";
import { openGraphBase, SITE_NAME } from "@/lib/seo";
import { siteUrl } from "@/lib/site";
import { themeInitScript } from "@/lib/theme";

import "../globals.css";

// Direction "Prognose" (specs/web-design REQ-5): self-hosted at build, latin-ext for DE and FR.
const display = Saira_Condensed({ variable: "--font-saira-condensed", subsets: ["latin", "latin-ext"], weight: ["600", "700"] });
const body = Barlow({ variable: "--font-barlow", subsets: ["latin", "latin-ext"], weight: ["400", "500", "600", "700"] });
const data = Azeret_Mono({ variable: "--font-azeret-mono", subsets: ["latin", "latin-ext"] });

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
        <ClientMessages scope="shared">{children}</ClientMessages>
      </body>
    </html>
  );
}
