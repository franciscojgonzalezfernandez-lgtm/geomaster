"use client";

import { useEffect, useRef, useState } from "react";

export type ScoreDemoData = { score: number; low: number; high: number; engines: { label: string; percent: number }[] };

type Labels = { title: string; lede: string; score: string; range: string; demo: string; engines: string };

/**
 * GEO Score on demo data: the number counts up and its 95 % interval opens when the card scrolls into
 * view (REQ-6, REQ-15, REQ-16). The server renders the final state; the client only rewinds it while the
 * card is still below the fold, so nothing a visitor has seen ever disappears. Bars move by transform.
 */
export function ScoreDemo({ data, labels, locale }: { data: ScoreDemoData; labels: Labels; locale: string }) {
  const ref = useRef<HTMLDivElement>(null);
  const [progress, setProgress] = useState(1);

  useEffect(() => {
    const el = ref.current;
    if (!el || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    if (el.getBoundingClientRect().top < window.innerHeight) return;
    setProgress(0);
    let frame = 0;
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (!entry?.isIntersecting) return;
        observer.disconnect();
        const start = performance.now();
        const step = (now: number) => {
          const p = Math.min(1, (now - start) / 1200);
          setProgress(1 - (1 - p) ** 3);
          if (p < 1) frame = requestAnimationFrame(step);
        };
        frame = requestAnimationFrame(step);
      },
      { threshold: 0.4 },
    );
    observer.observe(el);
    return () => {
      observer.disconnect();
      cancelAnimationFrame(frame);
    };
  }, []);

  const number = new Intl.NumberFormat(locale);
  const percent = new Intl.NumberFormat(locale, { style: "percent" });
  const mid = (data.low + data.high) / 2;
  const width = ((data.high - data.low) / 100) * progress;

  return (
    <section aria-labelledby="score-demo-title" className="mx-auto grid max-w-6xl items-center gap-10 px-4 py-16 sm:px-6 lg:grid-cols-2">
      <div className="flex flex-col gap-4">
        <h2 id="score-demo-title" className="font-display text-3xl font-bold uppercase sm:text-4xl">
          {labels.title}
        </h2>
        <p className="max-w-[34em] text-lg text-fg-2">{labels.lede}</p>
      </div>
      <figure ref={ref} className="rounded-md border border-line bg-panel p-6">
        <figcaption className="flex items-center justify-between gap-3 text-sm text-fg-3">
          <span>{labels.score}</span>
          <span className="rounded-sm border border-line-2 px-2 py-0.5 font-data text-xs text-fg-2">{labels.demo}</span>
        </figcaption>
        <p className="mt-2 flex items-baseline gap-3">
          <span className="font-display text-7xl leading-none font-bold tabular-nums">{number.format(Math.round(data.score * progress))}</span>
          <span className="font-data text-sm text-fg-2">{labels.range}</span>
        </p>
        <div aria-hidden="true" className="relative mt-4 h-2.5 rounded-full bg-line">
          <span
            className="absolute inset-y-0 left-0 w-full origin-left rounded-full bg-you/35"
            style={{ transform: `translateX(${mid - (width * 100) / 2}%) scaleX(${width})` }}
          />
          <span className="absolute -top-1 h-4.5 w-0.75 bg-you" style={{ left: `${data.score}%`, opacity: progress }} />
        </div>
        <ul aria-label={labels.engines} className="mt-6 flex flex-col gap-2">
          {data.engines.map((engine) => (
            <li key={engine.label} className="grid grid-cols-[5.5em_minmax(0,1fr)_3.5em] items-center gap-3 text-sm">
              <span>{engine.label}</span>
              <span aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-line">
                <span className="block h-full w-full origin-left rounded-full bg-you" style={{ transform: `scaleX(${(engine.percent / 100) * progress})` }} />
              </span>
              <span className="text-right font-data tabular-nums">{percent.format(engine.percent / 100)}</span>
            </li>
          ))}
        </ul>
      </figure>
    </section>
  );
}
