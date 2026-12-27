/**
 * Operator backoffice helpers (specs/budget-guard-backoffice T3, REQ-12, REQ-13).
 * Operators are the emails in `OPS_EMAILS` (comma-separated, case-insensitive); everyone else gets 404.
 */
export function isOpsEmail(email: string | null | undefined, list: string | undefined = process.env.OPS_EMAILS): boolean {
  return Boolean(email) && opsEmails(list).includes(email!.trim().toLowerCase());
}

/** The operators' addresses, lower-cased; empty when none is configured. */
export function opsEmails(list: string | undefined = process.env.OPS_EMAILS): string[] {
  return (list ?? "")
    .split(",")
    .map((e) => e.trim().toLowerCase())
    .filter(Boolean);
}

/** `YYYY-MM` from a search param, or `undefined` for the current month. */
export function opsMonth(value: string | string[] | undefined): string | undefined {
  return typeof value === "string" && /^\d{4}-(0[1-9]|1[0-2])$/.test(value) ? value : undefined;
}

/** The month before and after `YYYY-MM` (for navigation). */
export function adjacentMonths(month: string): { previous: string; next: string } {
  const [y, m] = month.split("-").map(Number) as [number, number];
  const fmt = (year: number, mon: number) => `${year}-${String(mon).padStart(2, "0")}`;
  return {
    previous: m === 1 ? fmt(y - 1, 12) : fmt(y, m - 1),
    next: m === 12 ? fmt(y + 1, 1) : fmt(y, m + 1),
  };
}
