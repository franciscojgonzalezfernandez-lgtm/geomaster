import type { components } from "@geomaster/api-contract";

import { ENGINES, LOCALES, type Engine, type Locale } from "@/lib/filters";
import { TOPICS, type Topic } from "@/lib/scan-errors";

/**
 * Answer list helpers (dashboard T5, REQ-17, REQ-19): filters read from the drill-down link and the
 * mention spans of an answer. Pure functions; core does the filtering, web only renders.
 */

type Mention = components["schemas"]["Mention"];
type Params = Record<string, string | string[] | undefined>;

export type AnswerFilters = {
  engine?: Engine;
  locale?: Locale;
  topic?: Topic;
  promptId?: string;
  brandId?: string;
  mentioned?: boolean;
  cursor?: string;
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
// Core cursors are opaque base64url.
const CURSOR = /^[A-Za-z0-9_-]{1,512}$/;

const one = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v);
function pick<T extends string>(v: string | undefined, allowed: readonly T[]): T | undefined {
  return (allowed as readonly string[]).includes(v ?? "") ? (v as T) : undefined;
}
const match = (v: string | undefined, re: RegExp) => (v && re.test(v) ? v : undefined);

/** Reads the answer filters from `searchParams`; malformed values are dropped, never sent to core. */
export function parseAnswerFilters(params: Params): AnswerFilters {
  const mentioned = one(params.mentioned);
  const f: AnswerFilters = {
    engine: pick(one(params.engine), ENGINES),
    locale: pick(one(params.locale), LOCALES),
    topic: pick(one(params.topic), TOPICS),
    promptId: match(one(params.promptId), UUID),
    brandId: match(one(params.brandId), UUID),
    mentioned: mentioned === "true" ? true : mentioned === "false" ? false : undefined,
    cursor: match(one(params.cursor), CURSOR),
  };
  return Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined)) as AnswerFilters;
}

/** Link to the answer list with these filters (drill-down, REQ-17). */
export function answersHref(base: string, f: AnswerFilters): string {
  const q = new URLSearchParams();
  for (const [k, v] of Object.entries(f)) if (v !== undefined) q.set(k, String(v));
  const s = q.toString();
  return `${base}/answers${s ? `?${s}` : ""}`;
}

export type Kind = "own" | "competitor" | "untracked";
export type Segment = { text: string; mark?: { label: string; kind: Kind } };

/**
 * Splits `text` into plain runs and mention spans. Each mention's extracted name (and its resolved
 * brand name) is found case-insensitively; earlier and longer matches win, so spans never overlap.
 */
export function highlight(text: string, mentions: Mention[]): Segment[] {
  const lower = text.toLowerCase();
  const hits: { start: number; end: number; label: string; kind: Kind }[] = [];
  for (const m of mentions) {
    const label = m.brandName ?? m.extractedName ?? "";
    const kind: Kind = m.brandKind === "own" || m.brandKind === "competitor" ? m.brandKind : "untracked";
    const names = [...new Set([m.extractedName, m.brandName].filter((n): n is string => !!n && n.trim().length > 1))];
    for (const name of names) {
      const needle = name.toLowerCase();
      for (let i = lower.indexOf(needle); i !== -1; i = lower.indexOf(needle, i + needle.length)) {
        hits.push({ start: i, end: i + needle.length, label, kind });
      }
    }
  }
  hits.sort((a, b) => a.start - b.start || b.end - a.end);
  const out: Segment[] = [];
  let at = 0;
  for (const h of hits) {
    if (h.start < at) continue;
    if (h.start > at) out.push({ text: text.slice(at, h.start) });
    out.push({ text: text.slice(h.start, h.end), mark: { label: h.label, kind: h.kind } });
    at = h.end;
  }
  if (at < text.length) out.push({ text: text.slice(at) });
  return out;
}
