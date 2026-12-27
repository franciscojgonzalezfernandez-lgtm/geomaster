import "server-only";

import type { paths } from "@geomaster/api-contract";
import createClient from "openapi-fetch";

import { auth } from "./auth";
import { coldStartFetch } from "./core-fetch";
import { db } from "./db";
import { freeToolClaims, serviceTokenClaims } from "./token-claims";

const coreUrl = () => process.env.CORE_URL ?? "http://localhost:8080";

/**
 * Mints a short-lived EdDSA service token. With an account it carries `acct` and `plan`; without
 * one it is the provisioning token core accepts only on `POST /v1/users/me`.
 */
async function mintServiceToken(
  userId: string,
  account?: { id: string; planId: string },
  ops = false,
): Promise<string> {
  const { token } = await auth.api.signJWT({ body: { payload: serviceTokenClaims(userId, account, Date.now(), ops) } });
  return token;
}

/** Waits up to 45 s for a stopped core machine to boot instead of failing the request. */
const coreFetch = coldStartFetch();

/** A typed core client whose every request carries the given bearer token. */
function clientWithToken(token: string) {
  return createClient<paths>({
    baseUrl: coreUrl(),
    headers: { Authorization: `Bearer ${token}` },
    fetch: coreFetch,
  });
}

/**
 * First-sign-in provisioning: core creates the user's personal account (idempotent; 201 or 200)
 * and returns it. Called from the session-create hook and as a fallback before any core call.
 */
export async function provisionAccount(userId: string): Promise<string> {
  const core = clientWithToken(await mintServiceToken(userId));
  const { data, response } = await core.POST("/v1/users/me");
  const accountId = data?.account?.id;
  if (!accountId) {
    throw new Error(`core provisioning failed: HTTP ${response.status}`);
  }
  return accountId;
}

/**
 * The plan is read at mint time, never cached in the session, so a plan change applies to the
 * next request. The join also re-checks membership (defence in depth; core checks it too).
 */
async function accountForMember(accountId: string, userId: string): Promise<{ id: string; planId: string } | null> {
  const { rows } = await db.query<{ id: string; plan_id: string }>(
    `SELECT a.id, a.plan_id
       FROM account a JOIN account_member m ON m.account_id = a.id
      WHERE a.id = $1 AND m.user_id = $2`,
    [accountId, userId],
  );
  return rows[0] ? { id: rows[0].id, planId: rows[0].plan_id } : null;
}

/** Session shape the helper needs; matches Better Auth's session with our additional field. */
export type CoreSession = {
  user: { id: string };
  session: { id: string; activeAccountId?: string | null };
};

/**
 * Typed core client for the signed-in user's active account. Provisions the account first when
 * the session has none (e.g. core was unreachable during sign-in) and stores it on the session.
 */
export async function coreFor(s: CoreSession, opts: { ops?: boolean } = {}) {
  let accountId = s.session.activeAccountId ?? null;
  if (!accountId) {
    accountId = await provisionAccount(s.user.id);
    await db.query("UPDATE auth_session SET active_account_id = $1 WHERE id = $2", [accountId, s.session.id]);
  }
  const account = await accountForMember(accountId, s.user.id);
  if (!account) {
    throw new Error("active account not found for this user");
  }
  return clientWithToken(await mintServiceToken(s.user.id, account, opts.ops === true));
}

/**
 * Typed core client for a user who is not signed in, for what an unsubscribe link may change
 * (specs/notifications T3). `null` when they belong to no account any more.
 */
export async function coreForUser(userId: string) {
  const { rows } = await db.query<{ account_id: string }>(
    "SELECT account_id FROM account_member WHERE user_id = $1 ORDER BY created_at LIMIT 1",
    [userId],
  );
  const account = rows[0] && (await accountForMember(rows[0].account_id, userId));
  return account ? clientWithToken(await mintServiceToken(userId, account)) : null;
}

/**
 * Typed core client acting as an owner of `accountId`, for server-to-server calls with no signed-in
 * user (the Stripe webhook, specs/billing T7). `null` when the account has no owner any more.
 */
export async function coreForAccountOwner(accountId: string) {
  const { rows } = await db.query<{ user_id: string; plan_id: string }>(
    `SELECT m.user_id, a.plan_id
       FROM account a JOIN account_member m ON m.account_id = a.id
      WHERE a.id = $1 AND m.role = 'owner'
      ORDER BY m.created_at
      LIMIT 1`,
    [accountId],
  );
  const owner = rows[0];
  if (!owner) return null;
  return clientWithToken(await mintServiceToken(owner.user_id, { id: accountId, planId: owner.plan_id }));
}

/**
 * Typed core client for the anonymous free tool (specs/free-tool T4). Call it to start a check only
 * after the Turnstile token was verified: core trusts web on that (REQ-4).
 */
export async function coreForFreeTool() {
  const { token } = await auth.api.signJWT({ body: { payload: freeToolClaims() } });
  return clientWithToken(token);
}
