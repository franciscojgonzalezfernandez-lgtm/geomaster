"use server";

import { headers } from "next/headers";

import { redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { confirmsDeletion, deletionError, type DeleteAccountState } from "@/lib/account-settings";
import { auth } from "@/lib/auth";
import { coreFor } from "@/lib/core";
import { getSession } from "@/lib/session";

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
