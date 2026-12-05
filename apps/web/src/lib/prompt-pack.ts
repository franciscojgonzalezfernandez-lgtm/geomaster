import type { components } from "@geomaster/api-contract";

/** A background prompt pack as core returns it (onboarding-agent REQ-24..REQ-27). */
export type PromptPack = components["schemas"]["PromptPackResponse"];

const REFUSALS = ["already_active", "frequency", "budget", "project_inactive", "no_prompts", "no_engines"] as const;

/** A message key under `Project.suggestions.errors` or `Project.refusals`. */
export type PackProblem = { ns: "errors" | "refusals"; key: string };

export type PackView =
  | { state: "none" }
  | { state: "running" }
  | { state: "finished"; ok: boolean; created: number; scanStarted: boolean; problem: PackProblem | null };

/** What the Prompts page shows for the latest pack (REQ-26, REQ-27). */
export function packView(pack: PromptPack | null | undefined): PackView {
  if (!pack) return { state: "none" };
  if (pack.status === "running") return { state: "running" };
  return {
    state: "finished",
    ok: pack.status === "done",
    created: pack.promptsCreated ?? 0,
    scanStarted: Boolean(pack.scanId),
    problem: packProblem(pack.error),
  };
}

export function packProblem(error: string | null | undefined): PackProblem | null {
  if (!error) return null;
  if (error === "prompts_limit") return { ns: "errors", key: "promptsLimit" };
  if (error === "suggestions_unavailable") return { ns: "errors", key: "unavailable" };
  if (error === "interrupted") return { ns: "errors", key: "interrupted" };
  if (error.startsWith("scan_")) {
    const reason = error.slice("scan_".length);
    return { ns: "refusals", key: (REFUSALS as readonly string[]).includes(reason) ? reason : "generic" };
  }
  return { ns: "errors", key: "generic" };
}
