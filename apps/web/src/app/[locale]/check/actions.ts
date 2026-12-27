"use server";

import { headers } from "next/headers";

import { redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { coreForFreeTool } from "@/lib/core";
import { clientKey, visitorIp } from "@/lib/free-tool/client-key";
import { CHECK_COUNTRIES, findCheckEngine, freeToolPublished } from "@/lib/free-tool/engines";
import { isEmail, refusal, type FreeCheckError, type FreeCheckState } from "@/lib/free-tool/errors";
import { emailCheckResult } from "@/lib/free-tool/result-email";
import { verifyTurnstile } from "@/lib/free-tool/turnstile";
import { alertFreeCheck } from "@/lib/signup-alert";

/**
 * Starts an anonymous check (specs/free-tool REQ-4, REQ-17). Turnstile comes first: without its yes nothing
 * else runs. The email stays in web: core never receives it.
 */
export async function startCheck(locale: string, slug: string, token: string, form: FormData): Promise<FreeCheckState> {
  const l = isAppLocale(locale) ? locale : routing.defaultLocale;
  const engine = findCheckEngine(slug);
  if (!engine || !freeToolPublished()) return { error: "unavailable" };
  if (!(await verifyTurnstile(token))) return { error: "verification" };

  const email = String(form.get("email") ?? "").trim();
  const domain = String(form.get("domain") ?? "").trim();
  const country = CHECK_COUNTRIES.find((c) => c === form.get("country")) ?? "CH";
  if (!domain) return { error: "domain" };
  if (!isEmail(email)) return { error: "email" };

  const started = await start({ domain, engine: engine.id, locale: l, country, clientKey: clientKey(visitorIp(await headers())) });
  if ("error" in started) return started;
  alertFreeCheck({ email, domain, engine: engine.name, locale: l, checkId: started.id });
  emailCheckResult({ email, locale: l, checkId: started.id });
  redirect({ href: `/check/result/${started.id}`, locale: l });
  return {};
}

type StartBody = { domain: string; engine: "openai" | "gemini" | "claude"; locale: "en" | "de" | "fr" | "es"; country: "CH" | "DE" | "AT" | "ES"; clientKey: string };

async function start(body: StartBody): Promise<{ id: string } | { error: FreeCheckError }> {
  try {
    const core = await coreForFreeTool();
    const { data, error, response } = await core.POST("/v1/free-checks", { body });
    return data?.id ? { id: data.id } : { error: refusal(response.status, error) };
  } catch (e) {
    console.error(`[free-check] not started: ${e instanceof Error ? e.message : String(e)}`);
    return { error: "unavailable" };
  }
}
