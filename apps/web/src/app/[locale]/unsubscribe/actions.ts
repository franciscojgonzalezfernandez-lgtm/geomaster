"use server";

import { emailKind, unsubscribeWithToken } from "@/lib/notifications";

export type UnsubscribeState = "done" | "invalid" | "error" | null;

/** The confirmed unsubscribe (specs/notifications REQ-8); the token in the link is all it needs. */
export async function unsubscribe(token: string, kind: string): Promise<UnsubscribeState> {
  try {
    return (await unsubscribeWithToken(token, emailKind(kind))) ? "done" : "invalid";
  } catch {
    return "error";
  }
}
