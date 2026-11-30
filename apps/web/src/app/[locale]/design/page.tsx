import { getFormatter, getTranslations } from "next-intl/server";

import type { Metadata } from "next";

import { DotMatrix, InsufficientData, RangeBar, RangeStat, ShareBars, WhiskerRow, WhiskerScale, type ShareRow } from "@/components/ui/data";
import { Outlook } from "@/components/ui/outlook";
import { SearchSuggestions } from "@/components/ui/search-suggestions";
import { ScanStrip } from "@/components/ui/scan-strip";
import { ui } from "@/components/ui/styles";
import { ThemeToggle } from "@/components/ui/theme-toggle";

/** Living gallery of the data components (specs/web-design T4) with synthetic demo data. Not indexed. */
export const metadata: Metadata = { robots: { index: false, follow: false } };

// Synthetic demo data for rideflumserberg.ch, the dogfooding project. Brand names are data, not UI strings.
const AXES = [
  { key: "presence", weight: 35, value: 20, low: 16, high: 25 },
  { key: "prominence", weight: 20, value: 46, low: 38, high: 55 },
  { key: "shareOfVoice", weight: 20, value: 18, low: 14, high: 23 },
  { key: "authority", weight: 15, value: 24, low: 17, high: 32 },
] as const;
const ENGINES = [
  { key: "openai", hits: 25, total: 96 },
  { key: "gemini", hits: 18, total: 96 },
  { key: "claude", hits: 14, total: 96 },
] as const;
const SHARES: ShareRow[] = [
  { name: "Swiss Ski School Flumserberg", share: 34, low: 29, high: 39, series: "rival-1" },
  { name: "Start Snowboarding", share: 22, low: 18, high: 27, series: "rival-2" },
  { name: "Ride Flumserberg", share: 18, low: 14, high: 23, series: "you" },
  { name: "Snowboardschule Walensee", share: 14, low: 10, high: 18, series: "rival-3" },
];

// Twelve weekly scan windows; the extractor changed before the seventh.
const TREND = [21, 22, 22, 24, 24, 26, 24, 26, 27, 29, 30, 32];
const FIRST_SCAN = Date.UTC(2026, 8, 14);

// Stand-in for Gemini's search entry point HTML: same shape (own <style>, chips linking to Google
// Search), not Google's markup. Real answers pass core's stored HTML through unchanged.
const DEMO_ANSWER =
  "Popular snowboard schools in Flumserberg include Swiss Ski School Flumserberg, Start Snowboarding and Ride Flumserberg, which offers small-group lessons for beginners.";
const DEMO_SUGGESTIONS = [
  "<style>.c{display:flex;gap:8px;overflow-x:auto;padding:4px 2px;font:14px/1.2 system-ui,sans-serif}",
  ".c a{flex:none;padding:8px 14px;border-radius:18px;border:1px solid #d2d2d2;color:#1f1f1f;background:#fff;text-decoration:none}",
  "@media (prefers-color-scheme:dark){.c a{border-color:#3c4043;color:#e3e3e3;background:#1f1f1f}}</style>",
  '<div class="c">',
  ...["snowboard school flumserberg", "snowboard lessons flumserberg beginners", "flumserberg snowboard kurs"].map(
    (q) => `<a href="https://www.google.com/search?q=${encodeURIComponent(q)}">${q}</a>`,
  ),
  "</div>",
].join("");

export default async function DesignGallery() {
  const format = await getFormatter();
  const outlook = TREND.map((value, i) => {
    const half = Math.round(9 - i * 0.25);
    return { label: format.dateTime(new Date(FIRST_SCAN + i * 7 * 86_400_000), { day: "numeric", month: "short", timeZone: "UTC" }), value, low: value - half, high: value + half };
  });
  const [t, tAxes, tEngine, tData] = await Promise.all([getTranslations("Design"), getTranslations("Axes"), getTranslations("Engines"), getTranslations("Data")]);
  const shares: ShareRow[] = [...SHARES, { name: tData("others"), share: 12, series: "neutral" }];
  return (
    <main id="main" className="mx-auto flex w-full max-w-[1320px] flex-col gap-6 px-4 py-8 sm:px-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className={ui.h1}>{t("title")}</h1>
          <p className={ui.muted}>{t("demo")}</p>
        </div>
        <ThemeToggle />
      </div>

      <div className="grid gap-4 lg:grid-cols-12">
        <div className="lg:col-span-12">
          <ScanStrip
            status="running"
            done={47}
            total={72}
            failed={2}
            engines={[
              { label: tEngine("openai"), done: 20, total: 24, failed: 1 },
              { label: tEngine("gemini"), done: 15, total: 24, failed: 1 },
              { label: tEngine("claude"), done: 12, total: 24, failed: 0 },
            ]}
          />
        </div>
        <section className={`${ui.card} flex flex-col gap-4 lg:col-span-12`} aria-labelledby="g-outlook">
          <h2 id="g-outlook" className={ui.h2}>{t("outlook")}</h2>
          <Outlook points={outlook} markers={[{ at: 6, label: "extractor v1.1" }]} projection={{ steps: 4, low: 35, high: 41 }} />
        </section>

        <section className={`${ui.card} lg:col-span-5`} aria-labelledby="g-score">
          <h2 id="g-score" className={`${ui.h2} mb-4`}>{t("score")}</h2>
          <RangeStat value={32} low={26} high={38} label={t("score")} />
        </section>

        <section className={`${ui.card} flex flex-col gap-3 lg:col-span-7`} aria-labelledby="g-axes">
          <h2 id="g-axes" className={ui.h2}>{t("axes")}</h2>
          {AXES.map((a) => (
            <WhiskerRow key={a.key} label={tAxes(a.key)} sub={tAxes("weight", { pct: a.weight })} value={a.value} low={a.low} high={a.high} />
          ))}
          <WhiskerRow label={tAxes("technical")} sub={tAxes("weight", { pct: 10 })} value={82} valueNote={tAxes("checks", { passed: 9, total: 11 })} />
          <WhiskerScale />
        </section>

        <section className={`${ui.card} flex flex-col gap-4 lg:col-span-12`} aria-labelledby="g-engines">
          <h2 id="g-engines" className={ui.h2}>{t("engines")}</h2>
          <div className="grid gap-6 md:grid-cols-3">
            {ENGINES.map((e) => (
              <div key={e.key} className="flex flex-col gap-2">
                <h3 className="font-display text-lg font-bold tracking-wide">{tEngine(e.key)}</h3>
                <DotMatrix total={e.total} hits={e.hits} />
              </div>
            ))}
          </div>
          <InsufficientData count={12} />
        </section>

        <section className={`${ui.card} lg:col-span-6`} aria-labelledby="g-share">
          <h2 id="g-share" className={`${ui.h2} mb-4`}>{t("share")}</h2>
          <ShareBars rows={shares} />
        </section>

        <section className={`${ui.card} flex flex-col gap-4 lg:col-span-6`} aria-labelledby="g-actions">
          <h2 id="g-actions" className={ui.h2}>{t("actions")}</h2>
          <RangeBar low={3} high={6} />
          <RangeBar low={2} high={5} />
          <RangeBar low={1} high={3} />
        </section>

        <section className={`${ui.card} flex flex-col gap-4 lg:col-span-12`} aria-labelledby="g-suggestions">
          <h2 id="g-suggestions" className={ui.h2}>{t("suggestions")}</h2>
          <p className="text-sm text-fg">{DEMO_ANSWER}</p>
          <SearchSuggestions html={DEMO_SUGGESTIONS} />
        </section>
      </div>
    </main>
  );
}
