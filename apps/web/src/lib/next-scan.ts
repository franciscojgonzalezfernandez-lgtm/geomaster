import type { Plan } from "@geomaster/plans";

/** What "weekly" means in plans.json; core's scheduler and planner use the same interval (scan-engine REQ-5). */
const WEEKLY_INTERVAL_MS = 7 * 24 * 60 * 60 * 1000;

export type ScanAvailability = { kind: "now" } | { kind: "from"; date: Date } | { kind: "used" };

/**
 * Whether the plan lets a project start a scan now (scan-engine REQ-23). Failed scans and key runs do not count, as
 * in core, which still has the last word when the user presses the button.
 */
export function scanAvailability(
  scans: { status?: string; scope?: string; createdAt?: string }[],
  frequency: Plan["scanFrequency"],
  now: number = Date.now(),
): ScanAvailability {
  const counted = scans.filter((s) => s.status !== "failed" && s.scope !== "key" && s.createdAt).map((s) => Date.parse(s.createdAt!));
  if (counted.length === 0) return { kind: "now" };
  if (frequency === "once") return { kind: "used" };
  const next = Math.max(...counted) + WEEKLY_INTERVAL_MS;
  return next > now ? { kind: "from", date: new Date(next) } : { kind: "now" };
}
