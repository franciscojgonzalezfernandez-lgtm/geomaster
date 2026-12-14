import type { Tone } from "./badge";

export type Level = "low" | "medium" | "high";

const FILLED: Record<Level, number> = { low: 1, medium: 2, high: 3 };
const INK: Record<Tone, string> = {
  good: "text-good",
  warn: "text-warn",
  bad: "text-bad",
  you: "text-you",
  neutral: "text-fg-3",
};
const HEIGHT = ["h-1.5", "h-2.5", "h-3.5"];

/**
 * A low / medium / high level as three rising bars with its name beside them (web-design REQ-23).
 * The bar count carries the level and the colour its meaning, so it never rests on colour alone;
 * `word` ("medium") is read out and shown on hover.
 */
export function LevelMeter({ label, level, word, tone }: { label: string; level: Level; word: string; tone: Tone }) {
  return (
    <span className="inline-flex items-center gap-1.5 text-xs whitespace-nowrap text-fg-2" title={`${label}: ${word}`}>
      <span aria-hidden="true" className={`flex items-end gap-0.5 ${INK[tone]}`}>
        {HEIGHT.map((h, i) => (
          <span key={h} className={`w-1 rounded-[1px] ${h} ${i < FILLED[level] ? "bg-current" : "bg-line-2"}`} />
        ))}
      </span>
      {label}
      <span className="sr-only">: {word}</span>
    </span>
  );
}

/** A count with its icon (45 answers): the number is seen, the sentence is read out and shown on hover. */
export function Count({ icon, value, text }: { icon: React.ReactNode; value: string | number; text: string }) {
  return (
    <span className="inline-flex items-center gap-1 font-data text-xs whitespace-nowrap text-fg-2" title={text}>
      {icon}
      <span aria-hidden="true">{value}</span>
      <span className="sr-only">{text}</span>
    </span>
  );
}
