import { TOPICS, type Topic } from "@/lib/scan-errors";

/**
 * Result-view filters kept in the URL (dashboard REQ-15, FR-DSH-05): engine, language and topic
 * apply to every figure, period only to the outlook. Unknown values are ignored, never sent to core.
 */

export const ENGINES = ["openai", "gemini", "claude"] as const;
export const LOCALES = ["en", "de", "fr", "es"] as const;
export const PERIODS = ["4w", "12w", "26w", "all"] as const;

export type Engine = (typeof ENGINES)[number];
export type Locale = (typeof LOCALES)[number];
export type Period = (typeof PERIODS)[number];

export type Filters = { engine?: Engine; locale?: Locale; topic?: Topic; period: Period };

type Params = Record<string, string | string[] | undefined>;

function pick<T extends string>(value: string | string[] | undefined, allowed: readonly T[]): T | undefined {
  const v = Array.isArray(value) ? value[0] : value;
  return (allowed as readonly string[]).includes(v ?? "") ? (v as T) : undefined;
}

/** Reads the filters from `searchParams`; the language must be one of the project's languages. */
export function parseFilters(params: Params, projectLocales: readonly string[] = LOCALES): Filters {
  const locale = pick(params.locale, LOCALES);
  return {
    engine: pick(params.engine, ENGINES),
    locale: locale && projectLocales.includes(locale) ? locale : undefined,
    topic: pick(params.topic, TOPICS),
    period: pick(params.period, PERIODS) ?? "12w",
  };
}

/** Query for the score summary: only the filters that are set. */
export function scoreQuery(f: Filters): { engine?: Engine; locale?: Locale; topic?: Topic } {
  return {
    ...(f.engine && { engine: f.engine }),
    ...(f.locale && { locale: f.locale }),
    ...(f.topic && { topic: f.topic }),
  };
}

/** History `from` date (YYYY-MM-DD, UTC) for the period; "all" leaves the plan's own limit. */
export function periodFrom(period: Period, now: Date): string | undefined {
  if (period === "all") return undefined;
  const weeks = Number.parseInt(period, 10);
  const from = new Date(now.getTime() - weeks * 7 * 24 * 60 * 60 * 1000);
  return from.toISOString().slice(0, 10);
}

/** Search string for a filter change: default period and unset filters are left out. */
export function filterSearch(f: Filters): string {
  const q = new URLSearchParams();
  if (f.engine) q.set("engine", f.engine);
  if (f.locale) q.set("locale", f.locale);
  if (f.topic) q.set("topic", f.topic);
  if (f.period !== "12w") q.set("period", f.period);
  const s = q.toString();
  return s ? `?${s}` : "";
}
