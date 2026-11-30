import { useFormatter, useTranslations } from "next-intl";

import { dotStates, intervalBox, MAX_DOTS, MIN_ANSWERS, scalePct } from "@/lib/ranges";

/**
 * Static data components of the "Prognose" design (specs/web-design T4). Server components:
 * every estimate is drawn with its 95% interval on one scale and printed as text too (REQ-6),
 * colour is never the only signal (REQ-4), strings come from the "Data" messages (REQ-18).
 */

export type Kind = "score" | "percent" | "points";
export type Series = "you" | "rival-1" | "rival-2" | "rival-3" | "neutral";

const SERIES_BG: Record<Series, string> = {
  you: "bg-you",
  "rival-1": "bg-rival-1",
  "rival-2": "bg-rival-2",
  "rival-3": "bg-rival-3",
  neutral: "bg-neutral",
};

function useValue(kind: Kind) {
  const format = useFormatter();
  return (v: number) =>
    kind === "percent"
      ? format.number(v / 100, { style: "percent", maximumFractionDigits: 0 })
      : format.number(v, { maximumFractionDigits: kind === "points" ? 0 : 1 });
}

/** Big estimate, "95% CI low–high" and the interval on a 0..max ruler. */
export function RangeStat({ value, low, high, label, kind = "score", max = 100 }: { value: number; low: number; high: number; label: string; kind?: Kind; max?: number }) {
  const t = useTranslations("Data");
  const fmt = useValue(kind);
  const box = intervalBox(low, high, max);
  return (
    <div className="flex flex-col gap-3">
      <p className="flex items-baseline gap-2">
        <span className="font-display text-7xl leading-none font-bold tracking-tight text-fg sm:text-8xl">{fmt(value)}</span>
        <span className="text-sm text-fg-3">
          {label}
          {kind === "score" && <> · {t("ofMax", { max })}</>}
        </span>
      </p>
      <p className="font-data text-sm text-fg-2">{t("ci", { low: fmt(low), high: fmt(high) })}</p>
      <div className="relative h-7 border-b border-line-2" aria-hidden="true">
        <span className="absolute top-1.5 h-4 border-x-2 border-you bg-you/30" style={{ left: `${box.left}%`, width: `${box.width}%` }} />
        <span className="absolute top-0.5 h-6 w-0.5 bg-fg" style={{ left: `${scalePct(value, max)}%` }} />
      </div>
      <div className="flex justify-between font-data text-[10px] text-fg-3" aria-hidden="true">
        <span>0</span>
        <span>{max / 2}</span>
        <span>{max}</span>
      </div>
    </div>
  );
}

/** One row of a dot-and-whisker chart: label, estimate dot, 95% whiskers, value and range as text. */
export function WhiskerRow({ label, sub, value, low, high, kind = "score", max = 100, valueNote }: { label: string; sub?: string; value: number; low?: number; high?: number; kind?: Kind; max?: number; valueNote?: string }) {
  const t = useTranslations("Data");
  const fmt = useValue(kind);
  const hasRange = low !== undefined && high !== undefined;
  const box = hasRange ? intervalBox(low, high, max) : null;
  return (
    <div className="grid grid-cols-[minmax(0,1fr)_5.5rem] items-center gap-x-3 gap-y-1 text-sm sm:grid-cols-[8.5rem_minmax(0,1fr)_5.5rem]">
      <div className="col-span-2 sm:col-span-1">
        <p className="font-semibold text-fg">{label}</p>
        {sub && <p className="text-xs text-fg-3">{sub}</p>}
      </div>
      <div className="relative h-5 border-l border-line-2 bg-[linear-gradient(90deg,var(--gm-grid)_1px,transparent_1px)] bg-[length:25%_100%]" aria-hidden="true">
        {box && <span className="absolute top-[9px] h-0.5 bg-you before:absolute before:-top-[5px] before:left-0 before:h-3 before:w-0.5 before:bg-you after:absolute after:-top-[5px] after:right-0 after:h-3 after:w-0.5 after:bg-you" style={{ left: `${box.left}%`, width: `${box.width}%` }} />}
        <span className="absolute top-1 size-3 -translate-x-1/2 rounded-full bg-you ring-3 ring-panel" style={{ left: `${scalePct(value, max)}%` }} />
      </div>
      <p className="text-right font-data">
        <span className="text-fg">{fmt(value)}</span>{" "}
        <span className="block text-xs text-fg-3">{hasRange ? t("range", { low: fmt(low), high: fmt(high) }) : valueNote}</span>
      </p>
    </div>
  );
}

/** Tick labels under a stack of WhiskerRows. */
export function WhiskerScale({ max = 100 }: { max?: number }) {
  const ticks = [0, 0.25, 0.5, 0.75, 1].map((f) => Math.round(f * max));
  return (
    <div className="hidden grid-cols-[8.5rem_minmax(0,1fr)_5.5rem] gap-x-3 font-data text-[10px] text-fg-3 sm:grid" aria-hidden="true">
      <span />
      <span className="flex justify-between">
        {ticks.map((v) => (
          <span key={v}>{v}</span>
        ))}
      </span>
    </div>
  );
}

/** One dot per answer, filled when it names you, with the count written out (REQ-8). */
export function DotMatrix({ total, hits }: { total: number; hits: number }) {
  const t = useTranslations("Data");
  const summary = t("ofAnswers", { hits, total });
  return (
    <figure className="flex flex-col gap-2">
      {total <= MAX_DOTS && (
        <div className="grid grid-cols-[repeat(12,minmax(0,1fr))] gap-1" role="img" aria-label={summary}>
          {dotStates(total, hits).map((hit, i) => (
            <span key={i} className={`aspect-square rounded-full border-[1.5px] ${hit ? "border-you bg-you" : "border-neutral"}`} />
          ))}
        </div>
      )}
      <figcaption className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-fg-3">
        <span className="font-data text-fg-2">{summary}</span>
        <span className="inline-flex items-center gap-1.5">
          <span className="size-2.5 rounded-full bg-you" aria-hidden="true" />
          {t("namesYou")}
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="size-2.5 rounded-full border-[1.5px] border-neutral" aria-hidden="true" />
          {t("namesOthers")}
        </span>
      </figcaption>
    </figure>
  );
}

/** Shown instead of a number when a breakdown has fewer than 30 answers (REQ-7). */
export function InsufficientData({ count, min = MIN_ANSWERS }: { count: number; min?: number }) {
  const t = useTranslations("Data");
  return (
    <p className="flex items-start gap-2 text-sm text-fg-2">
      <svg viewBox="0 0 24 24" className="mt-0.5 size-4 shrink-0 text-warn" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
        <path d="M12 3 2 21h20z" />
        <path d="M12 10v5M12 18v.5" />
      </svg>
      <span>
        <strong className="font-semibold text-warn">{t("insufficient")}</strong> {t("insufficientDetail", { count, min })}
      </span>
    </p>
  );
}

export type ShareRow = { name: string; share: number; low?: number; high?: number; series: Series };

/** Share-of-voice bars with 95% whiskers; your own row carries a "You" tag, not only a colour (REQ-4). */
export function ShareBars({ rows, max = 100 }: { rows: ShareRow[]; max?: number }) {
  const t = useTranslations("Data");
  const fmt = useValue("percent");
  return (
    <ul className="flex flex-col gap-3">
      {rows.map((row) => {
        const box = row.low !== undefined && row.high !== undefined ? intervalBox(row.low, row.high, max) : null;
        return (
          <li key={row.name} className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-3 gap-y-1 text-sm">
            <span className="flex min-w-0 items-center gap-2 text-fg">
              <span className="truncate">{row.name}</span>
              {row.series === "you" && <span className="rounded-sm bg-you px-1.5 text-[11px] font-bold text-you-ink">{t("you")}</span>}
            </span>
            <span className="text-right font-data text-fg">{fmt(row.share)}</span>
            <span className="relative col-span-2 h-2.5 rounded-sm bg-grid" aria-hidden="true">
              <span className={`absolute inset-y-0 left-0 rounded-sm ${SERIES_BG[row.series]}`} style={{ width: `${scalePct(row.share, max)}%` }} />
              {box && <span className="absolute -top-[3px] h-4 border-x-[1.5px] border-fg-2 after:absolute after:inset-x-0 after:top-[7px] after:h-px after:bg-fg-2" style={{ left: `${box.left}%`, width: `${box.width}%` }} />}
            </span>
          </li>
        );
      })}
    </ul>
  );
}

/** Point range of a recommendation on a shared 0..max scale, never a single ceiling (REQ-12). */
export function RangeBar({ low, high, max = 8 }: { low: number; high: number; max?: number }) {
  const t = useTranslations("Data");
  const box = intervalBox(low, high, max);
  return (
    <div className="flex flex-col gap-1">
      <span className="font-data text-xs font-semibold text-fg">{t("points", { low, high })}</span>
      <span className="relative h-2.5 border-l border-line-2 bg-[linear-gradient(90deg,var(--gm-grid)_1px,transparent_1px)] bg-[length:12.5%_100%]" aria-hidden="true">
        <span className="absolute inset-y-0 rounded-full bg-you" style={{ left: `${box.left}%`, width: `${box.width}%` }} />
      </span>
    </div>
  );
}
