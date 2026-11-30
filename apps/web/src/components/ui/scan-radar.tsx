"use client";

import { useEffect, useRef } from "react";

import { radarBlips, sectorStart, type RadarEngine } from "@/lib/radar";

/**
 * Live answer radar (specs/web-design T5, REQ-10, REQ-15, REQ-16): one sector per engine, a filled
 * blip per finished answer and a hollow one per failure. The final state is drawn on mount; the
 * sweep only runs while the scan is active, the radar is on screen and motion is allowed.
 * Loaded with next/dynamic from scan-radar-lazy.tsx so the canvas code stays off other pages.
 */

const TAU = Math.PI * 2;
const LAP_MS = 4200;
const TRAIL = 0.9;
const INNER = 0.38;
/** Room left and right of the rings for engine labels. */
export const LABEL_GUTTER = 48;

type Props = { engines: RadarEngine[]; active: boolean; size: number; showLabels?: boolean };

function token(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

export default function ScanRadar({ engines, active, size, showLabels = true }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  // Survives the 3-second router.refresh of a running scan, so the sweep never jumps back.
  const sweepRef = useRef(0);

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;

    const blips = radarBlips(engines);
    const width = size + (showLabels ? 2 * LABEL_GUTTER : 0);
    const reduce = matchMedia("(prefers-reduced-motion: reduce)");
    let frame = 0;
    let visible = true;
    let last = 0;

    const draw = (sweep: number | null) => {
      const dpr = Math.min(2, window.devicePixelRatio || 1);
      if (canvas.width !== Math.round(width * dpr)) {
        canvas.width = Math.round(width * dpr);
        canvas.height = Math.round(size * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, size);

      const [line, fg2, you, bad] = ["--gm-line-2", "--gm-fg-2", "--gm-you", "--gm-bad"].map(token);
      const cx = width / 2;
      const c = size / 2;
      const R = c - (showLabels ? 18 : 3);
      const r0 = R * INNER;
      const at = (a: number, r: number): [number, number] => [cx + Math.sin(a) * r, c - Math.cos(a) * r];

      ctx.strokeStyle = line;
      ctx.lineWidth = size < 120 ? 1.5 : 1;
      for (const k of [1, 0.69, INNER]) {
        ctx.beginPath();
        ctx.arc(cx, c, R * k, 0, TAU);
        ctx.stroke();
      }
      engines.forEach((e, i) => {
        const a = sectorStart(i, engines.length);
        ctx.beginPath();
        ctx.moveTo(...at(a, r0));
        ctx.lineTo(...at(a, R));
        ctx.stroke();
        if (showLabels) {
          const mid = a + Math.PI / engines.length;
          ctx.fillStyle = fg2;
          ctx.font = `600 11px ${getComputedStyle(canvas).fontFamily}`;
          // Labels sit outside the rim and grow away from it, so they never cross a ring.
          const side = Math.sin(mid);
          ctx.textAlign = side > 0.3 ? "left" : side < -0.3 ? "right" : "center";
          ctx.textBaseline = Math.cos(mid) > 0.3 ? "bottom" : Math.cos(mid) < -0.3 ? "top" : "middle";
          ctx.fillText(e.label.toUpperCase(), ...at(mid, R + 6));
        }
      });

      if (sweep !== null) {
        const start = sweep - Math.PI / 2 - TRAIL;
        if (typeof ctx.createConicGradient === "function") {
          const g = ctx.createConicGradient(start, cx, c);
          g.addColorStop(0, "transparent");
          g.addColorStop(TRAIL / TAU, you);
          g.addColorStop(TRAIL / TAU + 0.001, "transparent");
          ctx.globalAlpha = 0.28;
          ctx.fillStyle = g;
          ctx.beginPath();
          ctx.arc(cx, c, R, 0, TAU);
          ctx.arc(cx, c, r0, 0, TAU, true);
          ctx.fill();
          ctx.globalAlpha = 1;
        }
        ctx.strokeStyle = you;
        ctx.lineWidth = 2;
        ctx.beginPath();
        ctx.moveTo(...at(sweep, r0));
        ctx.lineTo(...at(sweep, R));
        ctx.stroke();
      }

      const dot = size < 120 ? 2 : 4;
      for (const b of blips) {
        const [x, y] = at(b.angle, r0 + 6 + b.r * (R - r0 - 12));
        // Blips the sweep just passed glow brighter; every blip is always drawn (REQ-15).
        const behind = sweep === null ? TAU : (sweep - b.angle + TAU) % TAU;
        ctx.beginPath();
        ctx.arc(x, y, behind < TRAIL ? dot + 1.5 : dot, 0, TAU);
        if (b.failed) {
          ctx.strokeStyle = bad;
          ctx.lineWidth = 1.5;
          ctx.stroke();
        } else {
          ctx.fillStyle = you;
          ctx.fill();
        }
      }
    };

    const tick = (t: number) => {
      if (last) sweepRef.current = (sweepRef.current + ((t - last) / LAP_MS) * TAU) % TAU;
      last = t;
      draw(sweepRef.current);
      frame = requestAnimationFrame(tick);
    };
    const stop = () => {
      cancelAnimationFrame(frame);
      frame = 0;
      last = 0;
    };
    const sync = () => {
      const run = active && visible && !reduce.matches && document.visibilityState === "visible";
      if (run && !frame) frame = requestAnimationFrame(tick);
      if (!run) {
        stop();
        draw(active && !reduce.matches ? sweepRef.current : null);
      }
    };

    draw(null);
    const io = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting;
      sync();
    });
    io.observe(canvas);
    const themeObserver = new MutationObserver(sync);
    themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });
    const scheme = matchMedia("(prefers-color-scheme: dark)");
    scheme.addEventListener("change", sync);
    reduce.addEventListener("change", sync);
    document.addEventListener("visibilitychange", sync);

    return () => {
      stop();
      io.disconnect();
      themeObserver.disconnect();
      scheme.removeEventListener("change", sync);
      reduce.removeEventListener("change", sync);
      document.removeEventListener("visibilitychange", sync);
    };
  }, [engines, active, size, showLabels]);

  return <canvas ref={canvasRef} aria-hidden="true" style={{ width: size + (showLabels ? 2 * LABEL_GUTTER : 0), height: size }} className="block" />;
}
