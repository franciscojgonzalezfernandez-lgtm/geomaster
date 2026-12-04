import type { components } from "@geomaster/api-contract";

import type { OutlookMarker, OutlookPoint, OutlookProjection } from "@/lib/outlook";

/**
 * Maps the geo-score summary and history views to the Overview's outlook card props (dashboard T2,
 * REQ-9, REQ-12, REQ-14). Pure functions: web only renders, core computes every number.
 */

type History = components["schemas"]["ScoreHistoryView"];
type Summary = components["schemas"]["ScoreSummaryView"];
type Change = components["schemas"]["Change"];

/**
 * Points with a number, labelled by `label(finishedAt)`. Insufficient points have no value and are
 * dropped; each marker moves to the first kept point at or after it, and markers past the last kept
 * point are dropped.
 */
export function outlookSeries(
  history: History,
  label: (finishedAt: string) => string,
  describe: (changes: Change[]) => string,
): { points: OutlookPoint[]; markers: OutlookMarker[]; projection?: OutlookProjection } {
  const kept: number[] = [];
  const points: OutlookPoint[] = [];
  (history.points ?? []).forEach((p, i) => {
    if (p.value == null || p.low == null || p.high == null || p.sufficient === false) return;
    kept.push(i);
    points.push({ label: label(p.finishedAt ?? ""), value: p.value, low: p.low, high: p.high });
  });
  const markers: OutlookMarker[] = [];
  for (const m of history.markers ?? []) {
    const at = kept.findIndex((i) => i >= (m.at ?? 0));
    // at 0 there is no earlier point to change from; two markers on one point merge.
    if (at <= 0 || !m.changes?.length) continue;
    const same = markers.find((x) => x.at === at);
    const text = describe(m.changes);
    if (same) same.label = `${same.label}; ${text}`;
    else markers.push({ at, label: text });
  }
  const pr = history.projection;
  const projection =
    pr?.steps != null && pr.low != null && pr.high != null && points.length > 0
      ? { steps: pr.steps, low: pr.low, high: pr.high }
      : undefined;
  return { points, markers, projection };
}

/** Counts behind the partial-scan note next to the score (REQ-14). */
export function windowNotes(summary: Summary): { partialScans: number; withoutData: number } {
  return {
    partialScans: (summary.window ?? []).filter((w) => w.status === "partial").length,
    withoutData: summary.answersWithoutData ?? 0,
  };
}

type Share = components["schemas"]["BrandShareView"];
type Series = "you" | "rival-1" | "rival-2" | "rival-3" | "neutral";
export type ShareRowView = { name: string; share: number; low?: number; high?: number; series: Series; brandId?: string };

const RIVALS: Series[] = ["rival-1", "rival-2", "rival-3"];

/**
 * Share-of-voice bars (REQ-11): the own brand first in the `you` series, then competitors by share
 * in `rival-1..3`, the rest `neutral`. Brands without a value are left out; the range is drawn only
 * when the estimate is sufficient.
 */
export function shareRows(shares: Share[]): ShareRowView[] {
  const row = (s: Share, series: Series): ShareRowView => ({
    name: s.name ?? "",
    share: s.share?.value ?? 0,
    ...(s.share?.sufficient && s.share.low != null && s.share.high != null && { low: s.share.low, high: s.share.high }),
    series,
    ...(s.brandId && { brandId: s.brandId }),
  });
  const withValue = shares.filter((s) => s.share?.value != null);
  const own = withValue.filter((s) => s.kind === "own").map((s) => row(s, "you"));
  const rivals = withValue
    .filter((s) => s.kind !== "own")
    .sort((a, b) => (b.share?.value ?? 0) - (a.share?.value ?? 0))
    .map((s, i) => row(s, RIVALS[i] ?? "neutral"));
  return [...own, ...rivals];
}
