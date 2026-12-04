import { TOPICS, type Topic } from "@/lib/scan-errors";

/** One AI-suggested prompt as core returns it (onboarding-agent REQ-1). */
export type Suggestion = { locale: string; topic: Topic; text: string };

/** A suggestion under review: the user can untick it or edit its text (REQ-16). */
export type Draft = Suggestion & { key: string; selected: boolean };

export type Profile = { brand: string; category: string; offering: string; location: string };

export type SuggestionError = "promptsLimit" | "unavailable" | "generic";

export type SuggestState = {
  error?: SuggestionError;
  allowed?: number;
  siteRead?: boolean;
  profile?: Profile | null;
  suggestions?: Suggestion[];
};

export type AcceptError = "promptsLimit" | "invalid" | "generic";
export type AcceptState = { error?: AcceptError; allowed?: number; created?: number; skipped?: number };

/** Longest prompt core accepts (scan-engine REQ-1). */
export const MAX_PROMPT_TEXT = 2000;

function props(problem: unknown): Record<string, unknown> {
  const p = (problem && typeof problem === "object" ? problem : {}) as Record<string, unknown>;
  return { ...((p.properties as Record<string, unknown> | undefined) ?? {}), ...p };
}

/** Core's problem for a suggestion request: 422 `limit=prompts` or 503 `reason=suggestions_unavailable` (REQ-3, REQ-11). */
export function suggestionProblem(problem: unknown): Pick<SuggestState, "error" | "allowed"> {
  const p = props(problem);
  if (p.limit === "prompts") return { error: "promptsLimit", allowed: Number(p.allowed) };
  if (p.reason === "suggestions_unavailable") return { error: "unavailable" };
  return { error: "generic" };
}

/** Core's problem for a batch accept: 422 `limit=prompts`, or an invalid field (REQ-13). */
export function acceptProblem(problem: unknown): Pick<AcceptState, "error" | "allowed"> {
  const p = props(problem);
  if (p.limit === "prompts") return { error: "promptsLimit", allowed: Number(p.allowed) };
  if (typeof p.field === "string") return { error: "invalid" };
  return { error: "generic" };
}

/** Keep only well-formed items: a known topic and a non-empty text. */
export function cleanSuggestions(raw: ReadonlyArray<{ locale?: string; topic?: string; text?: string }>): Suggestion[] {
  return raw.flatMap((s) =>
    s.locale && s.text?.trim() && (TOPICS as readonly string[]).includes(s.topic ?? "")
      ? [{ locale: s.locale, topic: s.topic as Topic, text: s.text.trim() }]
      : [],
  );
}

/** Every suggestion starts selected (REQ-16). */
export function toDrafts(suggestions: Suggestion[]): Draft[] {
  return suggestions.map((s, i) => ({ ...s, key: `${s.locale}-${i}`, selected: true }));
}

/** Drafts grouped by language (project order) then topic (display order); empty groups are left out. */
export function groupDrafts(drafts: Draft[], languages: readonly string[]) {
  return languages
    .map((locale) => ({
      locale,
      topics: TOPICS.map((topic) => ({
        topic,
        drafts: drafts.filter((d) => d.locale === locale && d.topic === topic),
      })).filter((g) => g.drafts.length > 0),
    }))
    .filter((g) => g.topics.length > 0);
}

/** What "Accept selected" sends: ticked drafts with their edited, trimmed, non-empty text. */
export function selectedPayload(drafts: Draft[]): Suggestion[] {
  return drafts
    .filter((d) => d.selected && d.text.trim())
    .map((d) => ({ locale: d.locale, topic: d.topic, text: d.text.trim().slice(0, MAX_PROMPT_TEXT) }));
}
