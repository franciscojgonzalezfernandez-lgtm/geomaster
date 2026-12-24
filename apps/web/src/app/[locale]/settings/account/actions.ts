"use server";

import { headers } from "next/headers";

import { redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { confirmsDeletion, deletionError, type DeleteAccountState } from "@/lib/account-settings";
import { auth } from "@/lib/auth";
import { coreFor } from "@/lib/core";
import { getSession } from "@/lib/session";

export type EmailChoiceState = { status: "saved" | "error"; scanEmails: boolean } | null;

/** Turn scan emails on or off for the signed-in user (specs/notifications REQ-7). */
export async function saveEmailChoice(_prev: EmailChoiceState, form: FormData): Promise<EmailChoiceState> {
  const scanEmails = form.get("scanEmails") === "on";
  const session = await getSession();
  if (!session) return { status: "error", scanEmails };
  try {
    const core = await coreFor(session);
    const { response } = await core.PATCH("/v1/users/me/notifications", { body: { scanEmails } });
    return { status: response.ok ? "saved" : "error", scanEmails };
  } catch {
    return { status: "error", scanEmails };
  }
}

/** Delete the account, its data and the user (REQ-18), then clear the session cookie. */
export async function deleteAccount(rawLocale: string, _prev: DeleteAccountState, form: FormData): Promise<DeleteAccountState> {
  const locale = isAppLocale(rawLocale) ? rawLocale : routing.defaultLocale;
  const session = await getSession();
  if (!session) return redirect({ href: "/signin", locale });
  if (!confirmsDeletion(form.get("email"), session.user.email)) return { error: "email" };

  const core = await coreFor(session);
  const { response } = await core.DELETE("/v1/account");
  if (!response.ok) return { error: deletionError(response.status) };
  try {
    await auth.api.signOut({ headers: await headers() });
  } catch {
    // The session row is already gone, so the cookie opens nothing.
  }
  return redirect({ href: "/account-deleted", locale });
}
