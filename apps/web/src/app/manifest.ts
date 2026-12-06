import type { MetadataRoute } from "next";

import { getTranslations } from "next-intl/server";

import { routing } from "@/i18n/routing";
import { SITE_NAME } from "@/lib/seo";

/** Web app manifest: name, brand colours and the radar mark icons (scripts/generate-icons.mjs). */
export default async function manifest(): Promise<MetadataRoute.Manifest> {
  const t = await getTranslations({ locale: routing.defaultLocale, namespace: "Metadata" });
  return {
    name: SITE_NAME,
    short_name: SITE_NAME,
    description: t("description"),
    start_url: `/${routing.defaultLocale}`,
    display: "standalone",
    background_color: "#06131a",
    theme_color: "#06131a",
    icons: [
      { src: "/icon.svg", sizes: "any", type: "image/svg+xml" },
      { src: "/icon-192.png", sizes: "192x192", type: "image/png" },
      { src: "/icon-512.png", sizes: "512x512", type: "image/png" },
      { src: "/icon-maskable-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
    ],
  };
}
