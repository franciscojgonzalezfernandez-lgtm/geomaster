"use server";

import { refresh } from "next/cache";

import { redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { coreFor } from "@/lib/core";
import { statusProblem } from "@/lib/recommendations";
import { promptProblem, scanRefusal, type AddPromptState, type StartScanState } from "@/lib/scan-errors";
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
