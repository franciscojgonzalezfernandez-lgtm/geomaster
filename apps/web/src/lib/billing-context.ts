import "server-only";

import type { BillingInterval, PlanId } from "@geomaster/plans";

import { coreFor } from "./core";
import { db } from "./db";
import type { getSession } from "./session";
import { LIVE_STATUSES } from "./stripe";

type Session = NonNullable<Awaited<ReturnType<typeof getSession>>>;

/** What the billing pages and routes need to know about the signed-in account; `null` when core does not answer. */
export async function billingContext(session: Session) {
  const core = await coreFor(session);
  const [{ data: account }, { data: current }] = await Promise.all([core.GET("/v1/account"), core.GET("/v1/billing")]);
  if (!account?.id || !current) return null;
  const { rows } = await db.query<{ role: string }>("SELECT role FROM account_member WHERE account_id = $1 AND user_id = $2", [
    account.id,
    session.user.id,
  ]);
  const planId = (current.planId ?? "free") as PlanId;
  const sub = current.subscription ?? null;
  const live = Boolean(sub?.status && LIVE_STATUSES.has(sub.status));
  /** A plan given by GEOMASTER, not paid for through Stripe (REQ-17). */
  const granted = planId !== "free" && (!live || sub?.planId !== planId);
  const interval: BillingInterval = sub?.billingInterval === "year" ? "year" : "month";
  return {
    accountId: account.id,
    owner: rows[0]?.role === "owner",
    planId,
    sub,
    live,
    granted,
    interval,
    /** The plan can be switched here: paid through Stripe, by the owner, and not already ending. */
    switchable: live && !granted && rows[0]?.role === "owner" && !sub?.cancelAtPeriodEnd,
  };
}
