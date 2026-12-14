import type { components } from "@geomaster/api-contract";

/** Pure helpers behind the Recommendations views (recommendations REQ-20..REQ-23). */

export type RecommendationSummary = components["schemas"]["RecommendationSummary"];
export type RecommendationDetail = components["schemas"]["RecommendationDetail"];
export type RecStatus = "open" | "in_progress" | "done" | "verified" | "no_impact" | "dismissed";
export type RecType = RecommendationSummary["type"];
type Lang = "en" | "de" | "fr" | "es";
type Engine = "openai" | "gemini" | "claude";

export const STATUSES: RecStatus[] = ["open", "in_progress", "done", "verified", "no_impact", "dismissed"];
const LANGS: Lang[] = ["en", "de", "fr", "es"];
const ENGINES: Engine[] = ["openai", "gemini", "claude"];

export type RecFilters = { status?: RecStatus; locale?: Lang; engine?: Engine };

const first = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v);
const pick = <T extends string>(v: string | undefined, allowed: readonly T[]) =>
  v && (allowed as readonly string[]).includes(v) ? (v as T) : undefined;

/** Filters from the query string; unknown values are ignored. */
export function parseRecFilters(query: Record<string, string | string[] | undefined>, languages: string[]): RecFilters {
  const locale = pick(first(query.locale), LANGS);
  return {
    status: pick(first(query.status), STATUSES),
    locale: locale && languages.includes(locale) ? locale : undefined,
    engine: pick(first(query.engine), ENGINES),
  };
}

export function recSearch(f: RecFilters): string {
  const q = new URLSearchParams();
  if (f.status) q.set("status", f.status);
  if (f.locale) q.set("locale", f.locale);
  if (f.engine) q.set("engine", f.engine);
  const s = q.toString();
  return s ? `?${s}` : "";
}

/**
 * Statuses a user can move a recommendation to (REQ-21): open ↔ in progress → done, any → dismissed,
 * dismissed → open. "Done" is offered only on plans with verification (REQ-17).
 */
export function statusTargets(status: RecStatus, verification: boolean): RecStatus[] {
  switch (status) {
    case "open":
      return verification ? ["in_progress", "done", "dismissed"] : ["in_progress", "dismissed"];
    case "in_progress":
      return verification ? ["open", "done", "dismissed"] : ["open", "dismissed"];
    case "done":
    case "verified":
    case "no_impact":
      return ["dismissed"];
    case "dismissed":
      return ["open"];
  }
}

/** Shared 0..max scale for the cards' range bars: at least 8 points, rounded up to a multiple of 4. */
export function pointsScale(items: { pointsHigh?: number }[]): number {
  const top = Math.max(0, ...items.map((i) => i.pointsHigh ?? 0));
  return Math.max(8, Math.ceil(top / 4) * 4);
}

/** Arguments for the template text of a type (REQ-8): target values with readable names. */
export function templateArgs(
  target: Record<string, string> | undefined,
  names: { topic: (t: string) => string; engine: (e: string) => string },
): { topic: string; competitor: string; domain: string; engine: string; brand: string } {
  const t = target ?? {};
  return {
    topic: t.topic ? names.topic(t.topic) : "",
    competitor: t.competitor ?? "",
    domain: t.domain ?? "",
    engine: t.engine ? names.engine(t.engine) : "",
    brand: t.brand ?? "",
  };
}

/** Problem from a failed status change, as a message key (REQ-21, REQ-17). */
export function statusProblem(status: number | undefined): "errorTransition" | "errorPlan" | "errorGeneric" {
  if (status === 409) return "errorTransition";
  if (status === 403) return "errorPlan";
  return "errorGeneric";
}

type Tone = "good" | "warn" | "bad" | "you" | "neutral";
type Level = "low" | "medium" | "high";

/**
 * Colour by meaning, not by size (web-design REQ-23): high impact and high confidence are good,
 * high effort is not.
 */
export function levelTone(kind: "impact" | "effort" | "confidence", level: Level): Tone {
  if (level === "medium") return "warn";
  if (kind === "effort") return level === "low" ? "good" : "bad";
  if (kind === "impact") return level === "high" ? "good" : "neutral";
  return level === "high" ? "good" : "bad";
}

export function priorityTone(label: string | undefined): Tone {
  return label === "p1" ? "bad" : label === "p2" ? "warn" : "neutral";
}

export function statusTone(status: RecStatus): Tone {
  switch (status) {
    case "in_progress":
      return "you";
    case "done":
    case "verified":
      return "good";
    case "no_impact":
      return "warn";
    default:
      return "neutral";
  }
}
