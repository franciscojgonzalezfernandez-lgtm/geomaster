import { ImageResponse } from "next/og";
import { getTranslations } from "next-intl/server";

import { DARK_PALETTE } from "@/components/blog/cover";
import { isAppLocale, routing } from "@/i18n/routing";
import { loadCheck } from "@/lib/free-tool/check";
import { CHECK_ENGINES } from "@/lib/free-tool/engines";
import { verdict } from "@/lib/free-tool/result";

/** Share image of a result (REQ-14): the verdict once there is one, the question of the tool until then. */
export const size = { width: 1200, height: 630 };
export const contentType = "image/png";
export const alt = "GEOMASTER";

const clip = (text: string, max: number) => (text.length > max ? `${text.slice(0, max - 1).trimEnd()}…` : text);

export default async function Image({ params }: { params: Promise<{ locale: string; id: string }> }) {
  const { locale, id } = await params;
  const l = isAppLocale(locale) ? locale : routing.defaultLocale;
  const [t, tTool, check] = await Promise.all([
    getTranslations({ locale: l, namespace: "FreeTool.result" }),
    getTranslations({ locale: l, namespace: "FreeTool" }),
    loadCheck(id),
  ]);
  const found = typeof check === "string" ? null : check;
  const engine = CHECK_ENGINES.find((e) => e.id === found?.engine)?.name ?? CHECK_ENGINES[0].name;
  const p = DARK_PALETTE;
  let headline = tTool("title", { engine });
  let detail = found?.domain ?? "";
  if (found?.status === "done") {
    const { brand, position, total } = verdict(found);
    headline = t(position === null ? "notNamed" : "named", { engine, brand: clip(brand, 40) });
    detail = position === null ? t("others", { count: total }) : t("position", { position, total });
  }

  return new ImageResponse(
    (
      <div style={{ width: "100%", height: "100%", display: "flex", flexDirection: "column", justifyContent: "space-between", background: p.bg, padding: 72 }}>
        <div style={{ display: "flex", justifyContent: "space-between", fontSize: 30, color: p.fg }}>
          <span style={{ letterSpacing: 6 }}>GEOMASTER</span>
          <span style={{ color: p.muted }}>{clip(found?.domain ?? "", 40)}</span>
        </div>
        <div style={{ display: "flex", flexDirection: "column", gap: 28 }}>
          <div style={{ display: "flex", fontSize: 76, lineHeight: 1.05, letterSpacing: -1, color: p.fg }}>{headline}</div>
          <div style={{ display: "flex", fontSize: 36, color: p.you }}>{clip(detail, 60)}</div>
        </div>
        <div style={{ display: "flex", fontSize: 26, color: p.muted }}>{tTool("sampleTitle")}</div>
      </div>
    ),
    size,
  );
}
