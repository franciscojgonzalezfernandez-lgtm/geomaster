"use client";

import { useEffect, useRef, useState } from "react";

import { parseDemoAnswer } from "@/lib/demo-answer";

type Labels = { title: string; lede: string; question: string; answer: string; cited: string; demo: string; replay: string; brand: string };

const STEP_MS = 70;

/** Puts a space between mentions and text, except before punctuation that follows a mention. */
function joinParts(parts: { words: string[] }[], nodes: React.ReactNode[]): React.ReactNode[] {
  return nodes.flatMap((node, i) => (i === 0 || /^[,.;:!?)]/.test(parts[i]?.words[0] ?? "") ? [node] : [" ", node]));
}

/**
 * Demo answer that reveals word by word, with the brand mention highlighted and rivals in bold, then the
 * cited domains (REQ-15, REQ-16). The whole answer is in the served HTML at full opacity; the client
 * rewinds it only while it is still below the fold, plays it once on arrival, and Replay runs it again.
 * Only opacity and transform move; reduced motion shows the finished answer and no Replay.
 */
export function LiveAnswer({ engine, cited, labels }: { engine: string; cited: string[]; labels: Labels }) {
  const parts = parseDemoAnswer(labels.answer);
  const words = parts.reduce((n, part) => n + part.words.length, 0);
  const ref = useRef<HTMLDivElement>(null);
  const [shown, setShown] = useState(Number.POSITIVE_INFINITY);
  const [motion, setMotion] = useState(false);

  useEffect(() => {
    const el = ref.current;
    if (!el || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    setMotion(true);
    if (el.getBoundingClientRect().top < window.innerHeight) return;
    setShown(0);
    const observer = new IntersectionObserver(
      ([entry]) => {
        if (!entry?.isIntersecting) return;
        observer.disconnect();
        setShown(1);
      },
      { threshold: 0.5 },
    );
    observer.observe(el);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    if (shown === 0 || shown > words + cited.length) return;
    const timer = setTimeout(() => setShown((n) => n + 1), shown > words ? STEP_MS * 2 : STEP_MS);
    return () => clearTimeout(timer);
  }, [shown, words, cited.length]);

  const starts = parts.map((_, p) => parts.slice(0, p).reduce((n, part) => n + part.words.length, 0));
  const word = (text: string, key: string, index: number) => {
    const on = index <= shown;
    return (
      <span key={key} className={`motion-safe:transition-opacity motion-safe:duration-(--gm-dur-mid) ${on ? "opacity-100" : "opacity-0"}`}>
        {text}
      </span>
    );
  };
  const spaced = (list: React.ReactNode[]) => list.flatMap((node, i) => (i === 0 ? [node] : [" ", node]));

  return (
    <section aria-labelledby="live-answer-title" className="mx-auto grid max-w-6xl items-center gap-10 px-4 py-16 sm:px-6 lg:grid-cols-[1fr_1.25fr]">
      <div className="flex flex-col gap-4">
        <h2 id="live-answer-title" className="font-display text-3xl font-bold uppercase sm:text-4xl">
          {labels.title}
        </h2>
        <p className="max-w-[34em] text-lg text-fg-2">{labels.lede}</p>
        {motion && (
          <button type="button" onClick={() => setShown(1)} className="btn-fill self-start rounded-md border border-line-2 px-4 py-2 font-semibold text-fg">
            {labels.replay}
          </button>
        )}
      </div>
      <figure ref={ref} className="rounded-md border border-line bg-panel p-5">
        <figcaption className="flex flex-wrap items-center gap-3 border-b border-line pb-3 text-fg-2">
          <span className="rounded-full bg-you px-2.5 py-0.5 font-data text-xs font-semibold text-you-ink">{engine}</span>
          <span className="flex-1">{labels.question}</span>
          <span className="rounded-sm border border-line-2 px-2 py-0.5 font-data text-xs text-fg-2">{labels.demo}</span>
        </figcaption>
        <p className="mt-4 text-lg leading-relaxed">
          {joinParts(
            parts,
            parts.map((part, p) => {
              const inner = spaced(part.words.map((w, i) => word(w, `${p}-${i}`, (starts[p] ?? 0) + i + 1)));
              if (part.kind === "brand") {
                return (
                  <mark key={p} className="rounded-sm bg-you px-1 text-you-ink" title={labels.brand}>
                    {inner}
                  </mark>
                );
              }
              if (part.kind === "rival") return <strong key={p}>{inner}</strong>;
              return <span key={p}>{inner}</span>;
            }),
          )}
        </p>
        <div className="mt-4 flex flex-wrap items-center gap-2">
          <span className="text-sm text-fg-3">{labels.cited}</span>
          <ul className="contents">
            {cited.map((domain, i) => (
              <li
                key={domain}
                className={`rounded-full border border-line-2 px-2.5 py-0.5 font-data text-xs text-fg-2 motion-safe:transition motion-safe:duration-(--gm-dur-mid) motion-safe:ease-out-expo ${words + i + 1 <= shown ? "translate-y-0 opacity-100" : "translate-y-1.5 opacity-0"}`}
              >
                {domain}
              </li>
            ))}
          </ul>
        </div>
      </figure>
    </section>
  );
}
