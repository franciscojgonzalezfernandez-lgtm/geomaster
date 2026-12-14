/**
 * Brands editor state and core 422 mapping (extraction-analysis T10, REQ-1..REQ-3, REQ-23).
 * Core answers with `field` (invalid or already used) or `limit: competitorsPerDomain` + `allowed`.
 */

export type BrandError = "name" | "domain" | "alias" | "taken" | "limit" | "generic";

export type BrandFormState = { error?: BrandError; allowed?: number; saved?: boolean };

/** A proposed competitor as the user edits it (onboarding-agent REQ-19). */
export type CompetitorRow = { name: string; domain: string; picked: boolean; error?: BrandError; allowed?: number };

export type CompetitorSuggestions = { rows?: CompetitorRow[]; siteRead?: boolean; error?: "unavailable" | "limit"; allowed?: number };

export function suggestionRows(suggestions: { name?: string; domain?: string }[] | undefined): CompetitorRow[] {
  return (suggestions ?? []).map((s) => ({ name: s.name ?? "", domain: s.domain ?? "", picked: true }));
}

const TAKEN = /already/i;

export function brandProblem(problem: unknown): Pick<BrandFormState, "error" | "allowed"> {
  const p = (problem && typeof problem === "object" ? problem : {}) as Record<string, unknown>;
  const all = { ...((p.properties as Record<string, unknown> | undefined) ?? {}), ...p };
  if (all.limit === "competitorsPerDomain") return { error: "limit", allowed: Number(all.allowed) };
  const detail = String(all.detail ?? "");
  if (all.field === "name" || all.field === "domain" || all.field === "value" || all.field === "aliases") {
    if (TAKEN.test(detail)) return { error: "taken" };
    return { error: all.field === "name" ? "name" : all.field === "domain" ? "domain" : "alias" };
  }
  return { error: "generic" };
}

/** Comma- or newline-separated alias names, trimmed, empty and duplicate entries dropped. */
export function splitAliases(raw: string): string[] {
  return [...new Set(raw.split(/[,\n]/).map((s) => s.trim()).filter(Boolean))];
}
