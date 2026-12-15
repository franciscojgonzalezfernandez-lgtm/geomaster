/**
 * Mention sentiment in one glance: a stacked bar (positive / neutral / negative) and the three counts
 * with + / = / − signs, so it never rests on colour alone. `text` is the full sentence, read out and
 * shown on hover. No mentions draws an empty hairline.
 */
export function SentimentBar({ positive, neutral, negative, text }: { positive: number; neutral: number; negative: number; text: string }) {
  const total = positive + neutral + negative;
  const parts = [
    { key: "positive", n: positive, sign: "+", bg: "bg-good", ink: "text-good" },
    { key: "neutral", n: neutral, sign: "=", bg: "bg-neutral", ink: "text-fg-2" },
    { key: "negative", n: negative, sign: "−", bg: "bg-bad", ink: "text-bad" },
  ];
  return (
    <span className="inline-flex items-center gap-2 font-data text-xs whitespace-nowrap" title={text}>
      <span aria-hidden="true" className={`flex w-16 shrink-0 gap-px overflow-hidden rounded-full ${total > 0 ? "h-1.5" : "h-px bg-line-2"}`}>
        {total > 0 && parts.filter((p) => p.n > 0).map((p) => <span key={p.key} className={p.bg} style={{ flexGrow: p.n }} />)}
      </span>
      {total > 0 && (
        <span aria-hidden="true" className="flex gap-2">
          {parts.map((p) => (
            <span key={p.key} className={p.n > 0 ? p.ink : "text-fg-3"}>
              {p.sign}
              {p.n}
            </span>
          ))}
        </span>
      )}
      <span className="sr-only">{text}</span>
    </span>
  );
}
