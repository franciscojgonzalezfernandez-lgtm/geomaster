import type { ReactNode } from "react";

import { Icon, type IconName } from "./icons";

export type Tone = "good" | "warn" | "bad" | "you" | "neutral";

/** Text and tint per meaning; literal class names so Tailwind sees them. */
export const TONE: Record<Tone, string> = {
  good: "bg-good/10 text-good",
  warn: "bg-warn/10 text-warn",
  bad: "bg-bad/10 text-bad",
  you: "bg-you/10 text-you",
  neutral: "bg-line text-fg-2",
};

/** The coloured left edge of a card that says how much it matters. */
export const STRIPE: Record<Tone, string> = {
  good: "border-l-4 border-l-good",
  warn: "border-l-4 border-l-warn",
  bad: "border-l-4 border-l-bad",
  you: "border-l-4 border-l-you",
  neutral: "border-l-4 border-l-line-2",
};

/** A state in one glance: tint, icon and word together, never colour alone (web-design REQ-4). */
export function Badge({ tone = "neutral", icon, children }: { tone?: Tone; icon?: IconName; children: ReactNode }) {
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold whitespace-nowrap ${TONE[tone]}`}>
      {icon && <Icon name={icon} className="size-3.5" />}
      {children}
    </span>
  );
}

/** A compact value tag (DE, ChatGPT). `gone` marks one that is taken away: struck through, not only red. */
export function Tag({ children, title, gone = false }: { children: ReactNode; title?: string; gone?: boolean }) {
  return (
    <span
      title={title}
      className={`rounded-sm border px-1.5 py-px font-data text-xs whitespace-nowrap ${gone ? "border-bad/40 text-bad line-through" : "border-line-2 text-fg"}`}
    >
      {children}
    </span>
  );
}
