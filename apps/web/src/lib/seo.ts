import type { Metadata } from "next";

import { routing, type AppLocale } from "@/i18n/routing";

export const SITE_NAME = "GEOMASTER";

/** Open Graph locale per interface language: Swiss variants for the DACH focus (PRD markets). */
const OG_LOCALE: Record<AppLocale, string> = { en: "en_GB", de: "de_CH", fr: "fr_CH", es: "es_ES" };

/**
 * Open Graph fields every public page shares. A page's `openGraph` replaces the layout's whole object,
 * so pages spread this instead of relying on inheritance.
 */
export function openGraphBase(locale: AppLocale): NonNullable<Metadata["openGraph"]> {
  return {
    siteName: SITE_NAME,
    locale: OG_LOCALE[locale],
    alternateLocale: routing.locales.filter((l) => l !== locale).map((l) => OG_LOCALE[l]),
  };
}

/** JSON-LD for a `<script type="application/ld+json">`; `<` is escaped so the JSON cannot close the tag. */
export function jsonLd(graph: object[]): string {
  return JSON.stringify({ "@context": "https://schema.org", "@graph": graph }).replace(/</g, "\\u003c");
}

/** The publisher node shared by the home page and blog posts. */
export function organization(base: string) {
  return { "@type": "Organization", "@id": `${base}/#organization`, name: SITE_NAME, url: base, logo: `${base}/icon-512.png` };
}
