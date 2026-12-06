import { notFound } from "next/navigation";
import { ImageResponse } from "next/og";
import { getTranslations } from "next-intl/server";

import { Cover, COVER_HEIGHT, COVER_WIDTH, DARK_PALETTE } from "@/components/blog/cover";
import { isAppLocale, routing } from "@/i18n/routing";
import { findPost, postsFor } from "@/lib/blog/posts";

/** Share image per post (specs/blog REQ-14): the cover with the localized title, 1200×630 PNG. */
export const size = { width: COVER_WIDTH, height: COVER_HEIGHT };
export const contentType = "image/png";

export async function generateStaticParams() {
  return routing.locales.flatMap((locale) => postsFor(locale).map((p) => ({ locale, slug: p.slug })));
}

export default async function Image({ params }: { params: Promise<{ locale: string; slug: string }> }) {
  const { locale, slug } = await params;
  const post = isAppLocale(locale) ? findPost(locale, slug) : undefined;
  if (!post) notFound();
  const t = await getTranslations({ locale: post.locale, namespace: "Blog" });
  const p = DARK_PALETTE;

  return new ImageResponse(
    (
      <div style={{ width: "100%", height: "100%", display: "flex", position: "relative", background: p.bg }}>
        <div style={{ position: "absolute", top: 0, left: 0, display: "flex" }}>
          <Cover id={post.id} palette={p} width={COVER_WIDTH} height={COVER_HEIGHT} />
        </div>
        <div
          style={{
            position: "absolute",
            left: 0,
            right: 0,
            bottom: 0,
            height: 330,
            display: "flex",
            backgroundImage: `linear-gradient(to bottom, rgba(8,27,36,0), rgba(8,27,36,0.92) 38%, ${p.bg})`,
          }}
        />
        <div style={{ position: "absolute", left: 64, right: 64, bottom: 52, display: "flex", flexDirection: "column", gap: 18 }}>
          <div style={{ display: "flex", alignItems: "center", gap: 16, fontSize: 24, letterSpacing: 2, color: p.you }}>
            <span style={{ color: p.fg, fontSize: 26, letterSpacing: 3 }}>GEOMASTER</span>
            <span style={{ color: p.muted }}>/</span>
            <span style={{ textTransform: "uppercase" }}>{t(`clusters.${post.cluster}.title`)}</span>
          </div>
          <div style={{ display: "flex", fontSize: post.title.length > 70 ? 50 : 60, lineHeight: 1.08, color: p.fg, letterSpacing: -1 }}>{post.title}</div>
        </div>
      </div>
    ),
    size,
  );
}
