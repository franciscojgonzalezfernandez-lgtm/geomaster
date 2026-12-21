import type { components } from "@geomaster/api-contract";

type Check = components["schemas"]["WebAuditCheck"];
type Tone = "good" | "warn" | "bad" | "neutral";

/** The web audit's checks, in display order (web-audit REQ-1). */
export const AUDIT_CHECKS = ["ai_bots", "llms_txt", "structured_data", "sitemap", "content_without_js", "hreflang"] as const;
export type AuditCheck = (typeof AUDIT_CHECKS)[number];

export function isAuditCheck(v: unknown): v is AuditCheck {
  return typeof v === "string" && (AUDIT_CHECKS as readonly string[]).includes(v);
}

/** The audit check a `technical` recommendation is about, or null for any other recommendation (web-audit REQ-9). */
export function technicalCheck(type: string | undefined, target: Record<string, string> | undefined): AuditCheck | null {
  return type === "technical" && isAuditCheck(target?.check) ? target.check : null;
}

/** Colour by meaning; the outcome word is always shown next to it (web-design REQ-4). */
export function outcomeTone(outcome: Check["outcome"]): Tone {
  switch (outcome) {
    case "pass":
      return "good";
    case "partial":
      return "warn";
    case "fail":
      return "bad";
    default:
      return "neutral";
  }
}

type Detail =
  | { key: "ai_bots.ok" }
  | { key: "ai_bots.blocked"; values: { bots: string } }
  | { key: "llms_txt.ok" | "llms_txt.missing" | "llms_txt.html" | "llms_txt.empty" }
  | { key: "structured_data.ok" | "structured_data.partial"; values: { types: string } }
  | { key: "structured_data.missing" | "structured_data.invalid" }
  | { key: "sitemap.ok" | "sitemap.missing" }
  | { key: "content_without_js.words"; values: { words: number; min: number } }
  | { key: "hreflang.ok" | "hreflang.single" }
  | { key: "hreflang.missing"; values: { languages: string } };

function list(v: unknown): string[] {
  return Array.isArray(v) ? v.filter((x): x is string => typeof x === "string") : [];
}

/** What decided a check, as a message key under `Audit.details` and its values, from the stored evidence. */
export function checkDetail(check: Check, languageName: (code: string) => string = (c) => c.toUpperCase()): Detail | null {
  const e = check.evidence ?? {};
  switch (check.id) {
    case "ai_bots": {
      const blocked = list(e.blocked);
      return blocked.length === 0 ? { key: "ai_bots.ok" } : { key: "ai_bots.blocked", values: { bots: blocked.join(", ") } };
    }
    case "llms_txt":
      if (check.outcome === "pass") return { key: "llms_txt.ok" };
      if (e.problem === "html_page") return { key: "llms_txt.html" };
      if (e.problem === "empty") return { key: "llms_txt.empty" };
      return { key: "llms_txt.missing" };
    case "structured_data": {
      const types = list(e.types).join(", ");
      if (check.outcome === "pass") return { key: "structured_data.ok", values: { types } };
      if (check.outcome === "partial") return { key: "structured_data.partial", values: { types } };
      return Number(e.invalid ?? 0) > 0 ? { key: "structured_data.invalid" } : { key: "structured_data.missing" };
    }
    case "sitemap":
      return check.outcome === "pass" ? { key: "sitemap.ok" } : { key: "sitemap.missing" };
    case "content_without_js":
      return { key: "content_without_js.words", values: { words: Number(e.words ?? 0), min: Number(e.minWords ?? 150) } };
    case "hreflang": {
      if (check.outcome === "not_applicable") return { key: "hreflang.single" };
      const missing = list(e.missing);
      return missing.length === 0
        ? { key: "hreflang.ok" }
        : { key: "hreflang.missing", values: { languages: missing.map(languageName).join(", ") } };
    }
    default:
      return null;
  }
}

/** A refused re-run as a message key under `Audit.refusals` (web-audit REQ-6). */
export function auditRefusal(status: number | undefined, error: unknown): "already_active" | "too_soon" | "generic" {
  const reason = (error as { reason?: unknown } | undefined)?.reason;
  if (status === 409 && reason === "already_active") return "already_active";
  if (status === 429 || reason === "too_soon") return "too_soon";
  return "generic";
}
