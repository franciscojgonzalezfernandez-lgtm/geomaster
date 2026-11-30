import type { Metadata } from "next";
import { Azeret_Mono, Barlow, Saira_Condensed } from "next/font/google";
import { notFound } from "next/navigation";
import { locale as rootLocale } from "next/root-params";
import { NextIntlClientProvider } from "next-intl";
import { getTranslations } from "next-intl/server";

import { isAppLocale, routing } from "@/i18n/routing";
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
  const t = await getTranslations("Metadata");
  return {
    title: t("title"),
    description: t("description"),
    // Absolute canonical and hreflang URLs need the public origin.
    metadataBase: new URL(process.env.SITE_URL ?? process.env.BETTER_AUTH_URL ?? "http://localhost:3000"),
  };
}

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
