/**
 * Geometry of the live answer radar (specs/web-design T5): one sector per engine, one blip per
 * finished answer. Positions are deterministic, so a blip keeps its place across the 3-second
 * refreshes of a running scan and server and client agree.
 */

export type RadarEngine = { label: string; done: number; total: number; failed: number };

/** A blip: angle in radians (0 = up, clockwise), radius 0..1 within the ring band, failed or not. */
export type Blip = { angle: number; r: number; failed: boolean };

/** Blips drawn per sector; above this, each blip stands for several answers. */
export const MAX_BLIPS_PER_ENGINE = 72;

const TAU = Math.PI * 2;
const GOLDEN = 0.6180339887498949;

/** Angle where sector `i` of `n` starts; sectors start at the top and run clockwise. */
export function sectorStart(i: number, n: number): number {
  return (i / Math.max(n, 1)) * TAU;
}

/** Deterministic blips for each engine: finished answers first, failures marked. */
export function radarBlips(engines: RadarEngine[]): Blip[] {
  const n = engines.length;
  const span = TAU / Math.max(n, 1);
  const pad = span * 0.06;
  const blips: Blip[] = [];
  engines.forEach((e, i) => {
    const total = Math.max(e.total, 0);
    const scale = total > MAX_BLIPS_PER_ENGINE ? MAX_BLIPS_PER_ENGINE / total : 1;
    const ok = Math.round(Math.max(e.done, 0) * scale);
    const failed = Math.round(Math.max(e.failed, 0) * scale);
    const slots = Math.max(Math.round(total * scale), ok + failed, 1);
    for (let k = 0; k < ok + failed; k++) {
      // Spread blips along the sector by slot, jitter the radius with the golden ratio.
      const along = (k + 0.5) / slots;
      blips.push({
        angle: sectorStart(i, n) + pad + along * (span - 2 * pad),
        r: (k * GOLDEN + i * 0.37) % 1,
        failed: k >= ok,
      });
    }
  });
  return blips;
}
