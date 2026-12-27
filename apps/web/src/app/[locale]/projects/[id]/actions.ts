"use server";

import { refresh } from "next/cache";

import { redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { auditRefusal } from "@/lib/audit";
import { artifactProblem, isArtifactType, parseEdit, type ArtifactProblem } from "@/lib/artifacts";
import { brandProblem, splitAliases, suggestionRows, type BrandFormState, type CompetitorRow, type CompetitorSuggestions } from "@/lib/brands";
import { profileProblem, profileValues, type ProfileFormState } from "@/lib/business-profile";
import { coreFor } from "@/lib/core";
import { statusProblem } from "@/lib/recommendations";
import { keyPromptProblem, promptProblem, scanRefusal, type AddPromptState, type KeyPromptState, type StartScanState } from "@/lib/scan-errors";
import { getSession } from "@/lib/session";

async function coreOrSignIn(locale: string) {
  const session = await getSession();
  if (!session) redirect({ href: "/signin", locale: isAppLocale(locale) ? locale : routing.defaultLocale });
  return coreFor(session!);
}

/** Add a hand-written prompt (scan-engine REQ-1): core checks the language, topic and the plan's prompt cap. */
export async function addPrompt(
  locale: string,
  projectId: string,
  _prev: AddPromptState,
  form: FormData,
): Promise<AddPromptState> {
  const values = {
    text: String(form.get("text") ?? "").trim(),
    locale: String(form.get("locale") ?? ""),
    topic: String(form.get("topic") ?? ""),
  };
  if (!values.text) return { error: "text", values };
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/prompts", {
    params: { path: { projectId } },
    body: values,
  });
  if (!data) return { ...promptProblem(error), values };
  refresh();
  return {};
}

/** Delete a prompt (REQ-2): it is not asked again; past answers keep their version. */
export async function deletePrompt(locale: string, projectId: string, promptId: string): Promise<void> {
  const core = await coreOrSignIn(locale);
  await core.DELETE("/v1/projects/{projectId}/prompts/{promptId}", {
    params: { path: { projectId, promptId } },
  });
  refresh();
}

/** Mark or unmark a key prompt (scan-engine REQ-24): core checks the plan's limit. */
export async function setKeyPrompt(
  locale: string,
  projectId: string,
  promptId: string,
  key: boolean,
  // eslint-disable-next-line @typescript-eslint/no-unused-vars -- useActionState passes the previous state first
  _prev: KeyPromptState,
): Promise<KeyPromptState> {
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.PATCH("/v1/projects/{projectId}/prompts/{promptId}", {
    params: { path: { projectId, promptId } },
    body: { key },
  });
  if (!data) return keyPromptProblem(error);
  refresh();
  return {};
}

/** Start a scan now (REQ-16); core's 409 `reason` becomes a localized message. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars -- useActionState passes the previous state first
export async function startScan(locale: string, projectId: string, _prev: StartScanState): Promise<StartScanState> {
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/scans", {
    params: { path: { projectId } },
  });
  if (!data) return { error: scanRefusal(error) };
  refresh();
  return {};
}

/** The first scan, started from the guided first run (onboarding-agent T7): on success the user lands on the project. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars -- useActionState passes the previous state first
export async function startFirstScan(locale: string, projectId: string, _prev: StartScanState): Promise<StartScanState> {
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/scans", {
    params: { path: { projectId } },
  });
  if (!data) return { error: scanRefusal(error) };
  return redirect({ href: `/projects/${projectId}`, locale: isAppLocale(locale) ? locale : routing.defaultLocale });
}

/** Retry a finished scan's failed answers now (REQ-20); its report is rebuilt when they finish. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars -- useActionState passes the previous state first
export async function retryScan(locale: string, scanId: string, _prev: StartScanState): Promise<StartScanState> {
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/scans/{scanId}/retry", {
    params: { path: { scanId } },
  });
  if (!data) return { error: scanRefusal(error) };
  refresh();
  return {};
}

/** Suggest, store and analyse in the background (onboarding-agent REQ-24); the page polls the pack. */
export async function startPromptPack(locale: string, projectId: string): Promise<{ error?: "generic" }> {
  const core = await coreOrSignIn(locale);
  const { data } = await core.POST("/v1/projects/{projectId}/prompt-pack", {
    params: { path: { projectId } },
  });
  if (!data) return { error: "generic" };
  refresh();
  return {};
}

/** Infer the business profile from the home page (onboarding-agent REQ-18); core stores it and never infers twice. */
export async function inferProfile(locale: string, projectId: string): Promise<{ error?: "unavailable" }> {
  const core = await coreOrSignIn(locale);
  const { data } = await core.POST("/v1/projects/{projectId}/profile/inference", {
    params: { path: { projectId } },
  });
  if (!data) return { error: "unavailable" };
  refresh();
  return {};
}

/** Confirm or correct the business profile (REQ-18); the first confirmation continues to `continueTo`: the next setup step (T7) or the project. */
export async function confirmProfile(
  locale: string,
  projectId: string,
  continueTo: string | null,
  _prev: ProfileFormState,
  form: FormData,
): Promise<ProfileFormState> {
  const values = profileValues(Object.fromEntries(form));
  if (!values.brand) return { error: "brand", values };
  if (!values.category) return { error: "category", values };
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.PUT("/v1/projects/{projectId}/profile", {
    params: { path: { projectId } },
    body: values,
  });
  if (!data) return { error: profileProblem(error), values };
  if (continueTo) redirect({ href: continueTo, locale: isAppLocale(locale) ? locale : routing.defaultLocale });
  refresh();
  return { saved: true, values: profileValues(data) };
}

export type RecStatusState = { saved?: boolean; error?: "errorTransition" | "errorPlan" | "errorGeneric" };

/** Move a recommendation along its lifecycle (recommendations REQ-21); core's 409/403 become messages. */
export async function changeRecommendationStatus(
  locale: string,
  projectId: string,
  recommendationId: string,
  _prev: RecStatusState,
  form: FormData,
): Promise<RecStatusState> {
  const status = String(form.get("status") ?? "");
  if (!["open", "in_progress", "done", "dismissed"].includes(status)) return { error: "errorGeneric" };
  const core = await coreOrSignIn(locale);
  const { data, response } = await core.PATCH("/v1/projects/{projectId}/recommendations/{recommendationId}", {
    params: { path: { projectId, recommendationId } },
    body: { status: status as "open" | "in_progress" | "done" | "dismissed" },
  });
  if (!data) return { error: statusProblem(response.status) };
  refresh();
  return { saved: true };
}

/** Add a competitor with optional domain and name aliases (extraction-analysis REQ-2); core enforces the plan limit. */
export async function addCompetitor(
  locale: string,
  projectId: string,
  _prev: BrandFormState,
  form: FormData,
): Promise<BrandFormState> {
  const name = String(form.get("name") ?? "").trim();
  if (!name) return { error: "name" };
  const domain = String(form.get("domain") ?? "").trim();
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/brands", {
    params: { path: { projectId } },
    body: { name, ...(domain && { domain }), aliases: splitAliases(String(form.get("aliases") ?? "")) },
  });
  if (!data) return brandProblem(error);
  refresh();
  return { saved: true };
}

/** Propose competitors for the plan's free slots (onboarding-agent REQ-19); core stores nothing. */
export async function suggestCompetitors(locale: string, projectId: string): Promise<CompetitorSuggestions> {
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/competitor-suggestions", {
    params: { path: { projectId } },
  });
  if (data) return { rows: suggestionRows(data.suggestions), siteRead: data.siteRead };
  const problem = brandProblem(error);
  return problem.error === "limit" ? { error: "limit", allowed: problem.allowed } : { error: "unavailable" };
}

/**
 * Detect the competitors and store them without a review step (onboarding-agent REQ-28, first run only).
 * Core already limits the proposals to the plan's free slots and drops brands that are tracked.
 */
export async function detectCompetitors(locale: string, projectId: string): Promise<{ added: number; error?: "unavailable" }> {
  const found = await suggestCompetitors(locale, projectId);
  if (found.error === "unavailable") return { added: 0, error: "unavailable" };
  const rows = found.rows ?? [];
  if (rows.length === 0) return { added: 0 };
  const refused = await addSuggestedCompetitors(locale, projectId, rows);
  return { added: rows.length - refused.length };
}

/** Add the picked proposals one by one (REQ-19); returns those core refused, each with its reason. */
export async function addSuggestedCompetitors(locale: string, projectId: string, rows: CompetitorRow[]): Promise<CompetitorRow[]> {
  const core = await coreOrSignIn(locale);
  const refused: CompetitorRow[] = [];
  for (const row of rows) {
    const name = String(row.name).trim();
    const domain = String(row.domain).trim();
    const { data, error } = await core.POST("/v1/projects/{projectId}/brands", {
      params: { path: { projectId } },
      body: { name, ...(domain && { domain }), aliases: [] },
    });
    if (!data) refused.push({ name, domain, picked: true, ...brandProblem(error) });
  }
  if (refused.length < rows.length) refresh();
  return refused;
}

/** Rename the own brand or a competitor (REQ-1). */
export async function renameBrand(
  locale: string,
  projectId: string,
  brandId: string,
  _prev: BrandFormState,
  form: FormData,
): Promise<BrandFormState> {
  const name = String(form.get("name") ?? "").trim();
  if (!name) return { error: "name" };
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.PATCH("/v1/projects/{projectId}/brands/{brandId}", {
    params: { path: { projectId, brandId } },
    body: { name },
  });
  if (!data) return brandProblem(error);
  refresh();
  return { saved: true };
}

/** Add a name or domain alias to a brand (REQ-1). */
export async function addAlias(
  locale: string,
  projectId: string,
  brandId: string,
  _prev: BrandFormState,
  form: FormData,
): Promise<BrandFormState> {
  const value = String(form.get("value") ?? "").trim();
  const kind = form.get("kind") === "domain" ? "domain" : "name";
  if (!value) return { error: "alias" };
  const core = await coreOrSignIn(locale);
  const { data, error } = await core.POST("/v1/projects/{projectId}/brands/{brandId}/aliases", {
    params: { path: { projectId, brandId } },
    body: { kind, value },
  });
  if (!data) return brandProblem(error);
  refresh();
  return { saved: true };
}

/** Delete a competitor (REQ-3): new scans stop resolving to it; past mentions keep it. */
export async function deleteCompetitor(locale: string, projectId: string, brandId: string): Promise<void> {
  const core = await coreOrSignIn(locale);
  await core.DELETE("/v1/projects/{projectId}/brands/{brandId}", { params: { path: { projectId, brandId } } });
  refresh();
}

/** Delete an alias (REQ-3). */
export async function deleteAlias(locale: string, projectId: string, brandId: string, aliasId: string): Promise<void> {
  const core = await coreOrSignIn(locale);
  await core.DELETE("/v1/projects/{projectId}/brands/{brandId}/aliases/{aliasId}", {
    params: { path: { projectId, brandId, aliasId } },
  });
  refresh();
}

export type ArtifactActionState = { error?: ArtifactProblem; saved?: boolean };

function problemBody(error: unknown): { reason?: string; limit?: string } {
  return error && typeof error === "object" ? (error as { reason?: string; limit?: string }) : {};
}

/** Ask core for an artifact (artifacts REQ-9, REQ-17..REQ-19), then open its page to watch it being written. */
export async function createArtifact(
  locale: string,
  projectId: string,
  recommendationId: string,
  _prev: ArtifactActionState,
  form: FormData,
): Promise<ArtifactActionState> {
  const type = String(form.get("type") ?? "");
  if (!isArtifactType(type)) return { error: "generic" };
  const core = await coreOrSignIn(locale);
  const { data, error, response } = await core.POST("/v1/projects/{projectId}/recommendations/{recommendationId}/artifacts", {
    params: { path: { projectId, recommendationId } },
    body: { type },
  });
  if (!data?.id) return { error: artifactProblem(response.status, problemBody(error)) };
  redirect({ href: `/projects/${projectId}/artifacts/${data.id}`, locale: isAppLocale(locale) ? locale : routing.defaultLocale });
  return {};
}

/** Write a new version of an artifact (REQ-15); counts against the month like a new one. */
export async function regenerateArtifact(locale: string, projectId: string, artifactId: string): Promise<ArtifactActionState> {
  const core = await coreOrSignIn(locale);
  const { data, error, response } = await core.POST("/v1/projects/{projectId}/artifacts/{artifactId}/regenerate", {
    params: { path: { projectId, artifactId } },
  });
  if (!data?.id) return { error: artifactProblem(response.status, problemBody(error)) };
  redirect({ href: `/projects/${projectId}/artifacts/${data.id}`, locale: isAppLocale(locale) ? locale : routing.defaultLocale });
  return {};
}

/** Save the user's edit, or clear it when `content` is empty (REQ-15); the generated version is kept. */
export async function editArtifact(
  locale: string,
  projectId: string,
  artifactId: string,
  _prev: ArtifactActionState,
  form: FormData,
): Promise<ArtifactActionState> {
  const raw = String(form.get("content") ?? "");
  const edited = raw === "" ? null : parseEdit(raw);
  if (raw !== "" && edited === null) return { error: "invalidJson" };
  if (edited && "jsonld" in edited) {
    try {
      JSON.parse(String(edited.jsonld));
    } catch {
      return { error: "invalidJson" };
    }
  }
  const core = await coreOrSignIn(locale);
  const { data, error, response } = await core.PATCH("/v1/projects/{projectId}/artifacts/{artifactId}", {
    params: { path: { projectId, artifactId } },
    body: { editedContent: edited ?? undefined },
  });
  if (!data) return { error: artifactProblem(response.status, problemBody(error)) };
  refresh();
  return { saved: true };
}

export type RerunAuditState = { error?: "already_active" | "too_soon" | "generic"; queued?: boolean };

/** Check the site again now (web-audit REQ-6); core refuses while one runs or right after one. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars -- useActionState passes the previous state first
export async function rerunAudit(locale: string, projectId: string, _prev: RerunAuditState): Promise<RerunAuditState> {
  const core = await coreOrSignIn(locale);
  const { data, error, response } = await core.POST("/v1/projects/{projectId}/audit", {
    params: { path: { projectId } },
  });
  if (!data) return { error: auditRefusal(response.status, error) };
  refresh();
  return { queued: true };
}
