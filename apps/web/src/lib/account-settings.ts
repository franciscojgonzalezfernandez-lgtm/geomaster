/** Why an account was not deleted; each code has a message in `AccountSettings.errors`. */
export type DeleteAccountError = "email" | "subscription" | "failed";
export type DeleteAccountState = { error?: DeleteAccountError };

/** The typed confirmation must be the signed-in user's own address (specs/accounts-projects REQ-18). */
export function confirmsDeletion(typed: unknown, email: string): boolean {
  return typeof typed === "string" && typed.trim().toLowerCase() === email.trim().toLowerCase();
}

/** Core answers 409 while a subscription would still renew. */
export function deletionError(status: number): DeleteAccountError {
  return status === 409 ? "subscription" : "failed";
}

type Subscription = { status?: string; cancelAtPeriodEnd?: boolean } | null | undefined;

/** Stripe would charge again: same rule as core's `hasRenewingSubscription`. */
export function willRenew(s: Subscription): boolean {
  return Boolean(s?.status && s.status !== "canceled" && s.status !== "incomplete_expired" && !s.cancelAtPeriodEnd);
}

export const exportFileName = (now: Date) => `geomaster-export-${now.toISOString().slice(0, 10)}.json`;
