/**
 * Data and geometry of the GEO Score outlook plume (specs/web-design T6, REQ-9): score line, 95%
 * band, version markers and an optional projection fan. Pure functions, so the canvas only draws.
 */

/** One scan window: tick label (formatted by the caller), estimate and its 95% interval. */
export type OutlookPoint = { label: string; value: number; low: number; high: number };
/** A formula, extractor or model version change that starts at point `at` (NFR-13). */
export type OutlookMarker = { at: number; label: string };
/** Where the open actions could take the score after `steps` more scans. */
export type OutlookProjection = { steps: number; low: number; high: number };

/** Top of the y axis: the highest value plus headroom, rounded up to a ten, never above 100. */
export function outlookMax(points: OutlookPoint[], projection?: OutlookProjection): number {
  const top = Math.max(10, ...points.map((p) => p.high), projection?.high ?? 0);
  return Math.min(100, Math.ceil((top + 5) / 10) * 10);
}

/** Y ticks every 10 (or 20 above 60), from 0 to max. */
export function outlookTicks(max: number): number[] {
  const step = max > 60 ? 20 : 10;
  return Array.from({ length: Math.floor(max / step) + 1 }, (_, i) => i * step);
}

/** Number of x slots: the scans plus the projected ones. */
export function outlookSlots(points: OutlookPoint[], projection?: OutlookProjection): number {
  return Math.max(points.length - 1 + (projection?.steps ?? 0), 1);
}

/** Deterministic noise in -1..1 for trace `s`, point `i`. */
function noise(s: number, i: number): number {
  const j = Math.sin(s * 12.9898 + i * 78.233) * 43758.5453;
  return (j - Math.floor(j) - 0.5) * 2;
}

/**
 * Ensemble traces that wander inside the band, a visual cue that the line is one draw among many
 * plausible ones (bootstrap). Each value stays within [low, high] of its point.
 */
export function ensembleTraces(points: OutlookPoint[], count = 14): number[][] {
  return Array.from({ length: count }, (_, s) =>
    points.map((p, i) => {
      const n = noise(s + 1, i) * 0.9;
      return n >= 0 ? p.value + n * (p.high - p.value) : p.value + n * (p.value - p.low);
    }),
  );
}

/** The fan from the last estimate to the projected range: rows of [slot, low, high]. */
export function projectionFan(points: OutlookPoint[], projection: OutlookProjection): [number, number, number][] {
  const last = points[points.length - 1];
  const start = points.length - 1;
  return Array.from({ length: projection.steps + 1 }, (_, k) => {
    const f = k / projection.steps;
    return [start + k, last.value + (projection.low - last.value) * f, last.value + (projection.high - last.value) * f];
  });
}
