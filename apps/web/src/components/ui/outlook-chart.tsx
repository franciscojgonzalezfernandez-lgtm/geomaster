"use client";

import { useEffect, useRef } from "react";

import { ensembleTraces, outlookMax, outlookSlots, outlookTicks, projectionFan, type OutlookMarker, type OutlookPoint, type OutlookProjection } from "@/lib/outlook";

/**
 * GEO Score outlook plume (specs/web-design T6, REQ-9, REQ-15, REQ-16): score line, 95% band,
 * ensemble traces, version markers and the projection fan. The complete chart is drawn on mount;
 * with motion allowed, the first time it scrolls into view the traces fade in and a highlight runs
 * along the line once. Nothing is hidden first, so the content never waits for the animation.
 * Loaded with next/dynamic from outlook-chart-lazy.tsx.
 */

const REVEAL_MS = 1500;

type Props = {
  points: OutlookPoint[];
  markers?: OutlookMarker[];
  projection?: OutlookProjection;
  /** Formatted projected range, e.g. "35–41", printed at the end of the fan. */
  projectionLabel?: string;
  height: number;
};

function token(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

function isDark(hex: string): boolean {
  const n = parseInt(hex.replace("#", ""), 16);
  return ((n >> 16) & 255) * 0.299 + ((n >> 8) & 255) * 0.587 + (n & 255) * 0.114 < 96;
}

export default function OutlookChart({ points, markers = [], projection, projectionLabel, height }: Props) {
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx || points.length === 0) return;

    const max = outlookMax(points, projection);
    const slots = outlookSlots(points, projection);
    const traces = ensembleTraces(points);
    const fan = projection ? projectionFan(points, projection) : null;
    const reduce = matchMedia("(prefers-reduced-motion: reduce)");
    let frame = 0;
    let played = false;

    /** p: 1 = final state; below 1, the reveal in progress (traces alpha, highlight position). */
    const draw = (p = 1) => {
      const width = canvas.clientWidth;
      const dpr = Math.min(2, window.devicePixelRatio || 1);
      if (canvas.width !== Math.round(width * dpr) || canvas.height !== Math.round(height * dpr)) {
        canvas.width = Math.round(width * dpr);
        canvas.height = Math.round(height * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, height);

      const [grid, fg, fg2, fg3, you, bg] = ["--gm-grid", "--gm-fg", "--gm-fg-2", "--gm-fg-3", "--gm-you", "--gm-bg"].map(token);
      const dataFont = getComputedStyle(document.documentElement).getPropertyValue("--font-azeret-mono").trim() || "monospace";
      const L = 30;
      const R = width - 10;
      const T = 18;
      const B = height - 24;
      const X = (slot: number) => L + (slot / slots) * (R - L);
      const Y = (v: number) => B - (v / max) * (B - T);

      ctx.font = `500 10px ${dataFont}`;
      ctx.lineWidth = 1;
      ctx.strokeStyle = grid;
      ctx.fillStyle = fg3;
      ctx.textAlign = "right";
      ctx.textBaseline = "middle";
      for (const v of outlookTicks(max)) {
        ctx.beginPath();
        ctx.moveTo(L, Y(v));
        ctx.lineTo(R, Y(v));
        ctx.stroke();
        ctx.fillText(String(v), L - 6, Y(v));
      }
      ctx.textAlign = "center";
      ctx.textBaseline = "alphabetic";
      // Thin out tick labels from the right so they never touch, whatever the locale's date width.
      const labelWidth = Math.max(...points.map((pt) => ctx.measureText(pt.label).width)) + 14;
      const every = Math.max(1, Math.ceil(labelWidth / ((R - L) / slots)));
      points.forEach((pt, i) => {
        if ((points.length - 1 - i) % every === 0) ctx.fillText(pt.label, X(i), height - 6);
      });

      // Version changes sit between the last point of the old version and the first of the new.
      ctx.strokeStyle = fg3;
      ctx.setLineDash([3, 3]);
      for (const m of markers) {
        const x = X(m.at - 0.5);
        ctx.beginPath();
        ctx.moveTo(x, T - 8);
        ctx.lineTo(x, B);
        ctx.stroke();
        ctx.textAlign = x > R - 90 ? "right" : "left";
        ctx.fillText(m.label, x + (x > R - 90 ? -5 : 5), T - 2);
      }
      ctx.setLineDash([]);

      const path = (values: number[]) => {
        ctx.beginPath();
        values.forEach((v, i) => (i ? ctx.lineTo(X(i), Y(v)) : ctx.moveTo(X(i), Y(v))));
      };

      // 95% band.
      ctx.beginPath();
      points.forEach((pt, i) => (i ? ctx.lineTo(X(i), Y(pt.high)) : ctx.moveTo(X(i), Y(pt.high))));
      for (let i = points.length - 1; i >= 0; i--) ctx.lineTo(X(i), Y(points[i].low));
      ctx.closePath();
      ctx.fillStyle = you;
      ctx.globalAlpha = 0.2;
      ctx.fill();

      // Ensemble traces.
      ctx.strokeStyle = you;
      ctx.globalAlpha = 0.13 * p;
      for (const trace of traces) {
        path(trace);
        ctx.stroke();
      }
      ctx.globalAlpha = 1;

      // Projection fan.
      if (fan) {
        ctx.beginPath();
        fan.forEach(([s, , hi], i) => (i ? ctx.lineTo(X(s), Y(hi)) : ctx.moveTo(X(s), Y(hi))));
        for (let i = fan.length - 1; i >= 0; i--) ctx.lineTo(X(fan[i][0]), Y(fan[i][1]));
        ctx.closePath();
        ctx.fillStyle = fg2;
        ctx.globalAlpha = 0.1;
        ctx.fill();
        ctx.globalAlpha = 1;
        ctx.strokeStyle = fg2;
        ctx.lineWidth = 1.5;
        ctx.setLineDash([5, 4]);
        for (const col of [1, 2] as const) {
          ctx.beginPath();
          fan.forEach((row, i) => (i ? ctx.lineTo(X(row[0]), Y(row[col])) : ctx.moveTo(X(row[0]), Y(row[col]))));
          ctx.stroke();
        }
        ctx.setLineDash([]);
        if (projectionLabel) {
          const [s, , hi] = fan[fan.length - 1];
          ctx.fillStyle = fg2;
          ctx.font = `600 11px ${dataFont}`;
          ctx.textAlign = "right";
          ctx.fillText(projectionLabel, X(s), Y(hi) - 8);
        }
      }

      // Score line, with a soft glow on dark grounds.
      path(points.map((pt) => pt.value));
      ctx.strokeStyle = you;
      ctx.lineWidth = 2.5;
      ctx.lineJoin = "round";
      ctx.shadowColor = you;
      ctx.shadowBlur = isDark(bg) ? 10 : 0;
      ctx.stroke();
      ctx.shadowBlur = 0;

      const lastIndex = points.length - 1;
      const last = points[lastIndex];
      ctx.fillStyle = you;
      ctx.beginPath();
      ctx.arc(X(lastIndex), Y(last.value), 5, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = fg;
      ctx.font = `600 12px ${dataFont}`;
      ctx.textAlign = "right";
      ctx.fillText(String(Math.round(last.value)), X(lastIndex) - 8, Y(last.value) - 9);

      // Reveal highlight travelling along the line.
      if (p < 1 && lastIndex > 0) {
        const pos = p * lastIndex;
        const i = Math.min(Math.floor(pos), lastIndex - 1);
        const f = pos - i;
        const v = points[i].value + (points[i + 1].value - points[i].value) * f;
        ctx.fillStyle = you;
        ctx.shadowColor = you;
        ctx.shadowBlur = 14;
        ctx.beginPath();
        ctx.arc(X(pos), Y(v), 4, 0, Math.PI * 2);
        ctx.fill();
        ctx.shadowBlur = 0;
      }
    };

    const play = () => {
      if (played || reduce.matches) return;
      played = true;
      const t0 = performance.now();
      const step = (t: number) => {
        const p = Math.min(1, (t - t0) / REVEAL_MS);
        draw(1 - Math.pow(1 - p, 3));
        frame = p < 1 ? requestAnimationFrame(step) : 0;
      };
      frame = requestAnimationFrame(step);
    };
    const redraw = () => {
      if (!frame) draw();
    };

    draw();
    const io = new IntersectionObserver(
      ([entry]) => {
        if (entry.isIntersecting) {
          io.disconnect();
          play();
        }
      },
      { threshold: 0.3 },
    );
    io.observe(canvas);
    const ro = new ResizeObserver(redraw);
    ro.observe(canvas);
    const themeObserver = new MutationObserver(redraw);
    themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });
    const scheme = matchMedia("(prefers-color-scheme: dark)");
    scheme.addEventListener("change", redraw);

    return () => {
      cancelAnimationFrame(frame);
      io.disconnect();
      ro.disconnect();
      themeObserver.disconnect();
      scheme.removeEventListener("change", redraw);
    };
  }, [points, markers, projection, projectionLabel, height]);

  return <canvas ref={canvasRef} aria-hidden="true" style={{ height }} className="block w-full" />;
}
