import { ImageResponse } from "next/og";
import { getTranslations } from "next-intl/server";

import { DARK_PALETTE } from "@/components/blog/cover";
import { isAppLocale, routing } from "@/i18n/routing";

/** Share image for the landing and the pages without their own (1200×630): the radar mark and the localized promise. */
export const size = { width: 1200, height: 630 };
export const contentType = "image/png";
export const alt = "GEOMASTER";

export function generateStaticParams() {
  return routing.locales.map((locale) => ({ locale }));
}

export default async function Image({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  const t = await getTranslations({ locale: isAppLocale(locale) ? locale : routing.defaultLocale, namespace: "Home" });
  const p = DARK_PALETTE;

  return new ImageResponse(
    (
      <div style={{ width: "100%", height: "100%", display: "flex", background: p.bg, padding: 72, alignItems: "center", gap: 64 }}>
        <div style={{ display: "flex", flexDirection: "column", flex: 1, gap: 28 }}>
          <div style={{ display: "flex", fontSize: 30, letterSpacing: 6, color: p.fg }}>GEOMASTER</div>
          <div style={{ display: "flex", flexDirection: "column", fontSize: 62, lineHeight: 1.06, color: p.fg, letterSpacing: -1 }}>
            <span>{t("headline")}</span>
            <span style={{ color: p.you }}>{t("headlineAccent")}</span>
          </div>
          <div style={{ display: "flex", fontSize: 26, color: p.muted, letterSpacing: 2 }}>ChatGPT · Gemini · Claude</div>
        </div>
        <svg width="360" height="360" viewBox="0 0 24 24" fill="none" strokeWidth="1.6">
          <circle cx="12" cy="12" r="10" stroke={p.you} />
          <circle cx="12" cy="12" r="5" stroke={p.you} strokeOpacity="0.55" />
          <path d="M12 12 19 5" stroke={p.fg} strokeLinecap="round" />
        </svg>
      </div>
    ),
    size,
  );
}
