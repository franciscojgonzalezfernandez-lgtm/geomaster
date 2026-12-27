export type FreeCheckError = "domain" | "email" | "verification" | "client_limit" | "domain_limit" | "daily_limit" | "paused" | "unavailable";

export type FreeCheckState = { error?: FreeCheckError };

/** Refusals where signing up still gets the visitor an answer (REQ-11). */
export const OFFER_SIGN_UP: readonly FreeCheckError[] = ["client_limit", "domain_limit", "daily_limit", "paused", "unavailable"];

/** Core's refusal as a message key: 422 is the domain (the rest is not typed by the visitor), `reason` the others. */
export function refusal(status: number, problem: unknown): FreeCheckError {
  if (status === 422) return "domain";
  const p = (problem ?? {}) as { reason?: unknown; properties?: { reason?: unknown } };
  const reason = p.reason ?? p.properties?.reason;
  if (reason === "client_limit" || reason === "domain_limit" || reason === "daily_limit") return reason;
  return reason === "free_tool_paused" ? "paused" : "unavailable";
}

/** Shape only: nobody confirms the address, and a typo is the visitor's loss. */
export const isEmail = (value: string): boolean => value.length <= 254 && /^[^\s@,;<>"]+@[^\s@,;<>"]+\.[^\s@,;<>".]{2,}$/.test(value);
