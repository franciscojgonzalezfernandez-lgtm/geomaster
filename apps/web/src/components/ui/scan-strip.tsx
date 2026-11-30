import { useTranslations } from "next-intl";

import type { RadarEngine } from "@/lib/radar";

import { ScanRadar } from "./scan-radar-lazy";

/**
 * Live scan strip (specs/web-design REQ-10): the answer radar next to counts per engine. The counts
 * sit in a polite live region, so screen readers hear progress without the canvas.
 */
export function ScanStrip({ status, done, total, failed, engines }: { status: "queued" | "running"; done: number; total: number; failed: number; engines: RadarEngine[] }) {
  const t = useTranslations("Project");
  const progress = t("scanProgress", { done, total, failed });
  return (
    <section aria-labelledby="live-heading" className="flex flex-col items-center gap-5 rounded-md border border-line bg-panel p-5 sm:flex-row sm:items-center sm:gap-8">
      <ScanRadar engines={engines} active={status === "running"} size={180} label={t("live.radarLabel", { progress })} />
      <div className="flex w-full min-w-0 flex-col gap-3">
        <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
          <h2 id="live-heading" className="font-display text-2xl font-bold tracking-tight text-fg uppercase">
            {t("live.title")}
          </h2>
          <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-you uppercase">
            <span className="size-2 rounded-full bg-you motion-safe:animate-pulse" aria-hidden="true" />
            {t(`scanStatus.${status}`)}
          </span>
        </div>
        <div role="status" aria-live="polite" className="flex flex-col gap-2">
          <p className="font-data text-sm text-fg">{progress}</p>
          <ul className="grid gap-1.5 text-sm">
            {engines.map((e) => (
              <li key={e.label} className="grid grid-cols-[minmax(0,1fr)_auto] items-baseline gap-x-3 gap-y-1">
                <span className="text-fg-2">{e.label}</span>
                <span className="font-data text-xs text-fg-2">{t("engineProgress", { done: e.done, total: e.total, failed: e.failed })}</span>
                <span className="relative col-span-2 h-1.5 rounded-full bg-grid" aria-hidden="true">
                  <span className="absolute inset-y-0 left-0 rounded-full bg-you" style={{ width: `${e.total ? (e.done / e.total) * 100 : 0}%` }} />
                  <span
                    className="absolute inset-y-0 rounded-full bg-bad"
                    style={{ left: `${e.total ? (e.done / e.total) * 100 : 0}%`, width: `${e.total ? (e.failed / e.total) * 100 : 0}%` }}
                  />
                </span>
              </li>
            ))}
          </ul>
        </div>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-fg-3">
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2.5 rounded-full bg-you" aria-hidden="true" />
            {t("live.legendDone")}
          </span>
          <span className="inline-flex items-center gap-1.5">
            <span className="size-2.5 rounded-full border-[1.5px] border-bad" aria-hidden="true" />
            {t("live.legendFailed")}
          </span>
          <span>{t("live.note")}</span>
        </div>
      </div>
    </section>
  );
}
