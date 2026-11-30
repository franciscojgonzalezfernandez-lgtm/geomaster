/** Pure helpers behind the data components (specs/web-design REQ-6, REQ-7, REQ-8, REQ-12). */

/** Below this many answers a breakdown shows "Not enough data" instead of a number (PRD measurement rules). */
export const MIN_ANSWERS = 30;

/** Position of a value on a 0..max scale, as a percentage clamped to 0..100. */
export function scalePct(value: number, max = 100): number {
  if (!Number.isFinite(value) || max <= 0) return 0;
  return Math.min(100, Math.max(0, (value / max) * 100));
}

/** Left offset and width (both %) of an interval on a 0..max scale; low and high may arrive swapped. */
export function intervalBox(low: number, high: number, max = 100): { left: number; width: number } {
  const a = scalePct(Math.min(low, high), max);
  const b = scalePct(Math.max(low, high), max);
  return { left: a, width: b - a };
}

export const isSufficient = (answers: number, min = MIN_ANSWERS) => answers >= min;

/** Dots for a matrix: hits first, so "25 of 96" can be counted at a glance. Hits are clamped to 0..total. */
export function dotStates(total: number, hits: number): boolean[] {
  const n = Math.max(0, Math.floor(total));
  const h = Math.min(n, Math.max(0, Math.floor(hits)));
  return Array.from({ length: n }, (_, i) => i < h);
}

/** Largest matrix drawn dot by dot; above it the component shows the counts only. */
export const MAX_DOTS = 600;
