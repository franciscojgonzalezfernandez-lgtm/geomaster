import type { components } from "@geomaster/api-contract";

import type { OutlookMarker, OutlookPoint, OutlookProjection } from "@/lib/outlook";

/**
 * Maps the core score views to the Overview's component props (specs/dashboard T2, REQ-9,
 * REQ-12..REQ-14). Pure functions: core does the statistics, web only rounds for display.
 */

type Summary = components["schemas"]["ScoreSummaryView"];
type History = components["schemas"]["ScoreHistoryView"];
type Estimate = components["schemas"]["EstimateView"];
type Change = components["schemas"]["Change"];

/** What the outlook card shows: the score, an insufficient-data note, or the empty state. */
export type ScoreCard =
  | { kind: "empty"; scanning: boolean }
  | { kind: "insufficient"; count: number; min: number }
  | { kind: "score"; value: number; low: number; high: number };

/** Below `minAnswers`, or without a value, the card shows InsufficientData (REQ-12). */
export function scoreCard(summary: Summary | undefined): ScoreCard {
  if (!summary || summary.state !== "ready") return { kind: "empty", scanning: summary?.state === "scanning" };
  const s: Estimate = summary.score ?? { n: 0, sufficient: false };
  if (!s.sufficient || s.value == null || s.low == null || s.high == null) {
    return { kind: "insufficient", count: s.n ?? summary.answers ?? 0, min: summary.minAnswers ?? 30 };
  }
  return { kind: "score", value: round1(s.value), low: round1(s.low), high: round1(s.high) };
}

/** Partial scans and answers without extracted data in the window, for the note next to the score (REQ-14). */
export function windowNote(summary: Summary | undefined): { partialScans: number; withoutData: number; answers: number } | null {
  if (!summary || summary.state !== "ready") return null;
  const partialScans = (summary.window ?? []).filter((w) => w.status === "partial").length;
  const withoutData = summary.answersWithoutData ?? 0;
  if (partialScans === 0 && withoutData === 0) return null;
  return { partialScans, withoutData, answers: summary.answers ?? 0 };
}

/**
 * Outlook points from the history: only sufficient points with a full interval are drawn; marker
 * indices are remapped to the drawn points so a dropped point never shifts a version line.
 */
export function outlookData(
  history: History | undefined,
  formatDate: (iso: string) => string,
  changeLabel: (c: Change) => string,
): { points: OutlookPoint[]; markers: OutlookMarker[]; projection?: OutlookProjection } {
  const raw = history?.points ?? [];
  const index = new Map<number, number>();
  const points: OutlookPoint[] = [];
  raw.forEach((p, i) => {
    if (!p.sufficient || p.value == null || p.low == null || p.high == null || !p.finishedAt) return;
    index.set(i, points.length);
    points.push({ label: formatDate(p.finishedAt), value: round1(p.value), low: round1(p.low), high: round1(p.high) });
  });
  const markers: OutlookMarker[] = [];
  for (const m of history?.markers ?? []) {
    const at = m.at == null ? undefined : index.get(m.at);
    if (at === undefined || at === 0) continue;
    markers.push({ at, label: (m.changes ?? []).map(changeLabel).join(", ") });
  }
  const pr = history?.projection;
  const projection =
    pr && pr.low != null && pr.high != null && pr.steps != null && points.length > 0
      ? { steps: pr.steps, low: round1(pr.low), high: round1(pr.high) }
      : undefined;
  return { points, markers, projection };
}

function round1(v: number): number {
  return Math.round(v * 10) / 10;
}
