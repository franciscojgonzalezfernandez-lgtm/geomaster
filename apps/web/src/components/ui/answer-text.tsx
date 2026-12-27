import type { Kind, Segment } from "@/lib/answers";

const MARK: Record<Kind, string> = {
  own: "bg-you/20 text-fg underline decoration-you decoration-2 underline-offset-2",
  competitor: "bg-rival-1/20 text-fg underline decoration-rival-1 decoration-dashed decoration-2 underline-offset-2",
  untracked: "bg-panel-2 text-fg underline decoration-dotted underline-offset-2",
};

/** A literal answer as plain text with its brands marked; `kindLabel` says what each mark means, also to screen readers. */
export function AnswerText({ segments, kindLabel, lang, className = "text-sm" }: { segments: Segment[]; kindLabel: (kind: Kind) => string; lang?: string; className?: string }) {
  return (
    <p lang={lang} className={`leading-relaxed break-words whitespace-pre-line text-fg ${className}`}>
      {segments.map((s, i) =>
        s.mark ? (
          <mark key={i} title={`${s.mark.label} (${kindLabel(s.mark.kind)})`} className={`rounded-xs px-0.5 ${MARK[s.mark.kind]}`}>
            {s.text}
            <span className="sr-only"> ({kindLabel(s.mark.kind)})</span>
          </mark>
        ) : (
          s.text
        ),
      )}
    </p>
  );
}
