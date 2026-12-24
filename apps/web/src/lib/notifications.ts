import "server-only";

import type { PlanId } from "@geomaster/plans";

import { isAppLocale, routing } from "@/i18n/routing";

import { db } from "./db";
import { coreForUser } from "./core";
import { sendEmail } from "./email";
import { scanEmail, type StoredScore } from "./notification-email";
import { siteUrl } from "./site";

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

interface Row {
  kind: string;
  email: string;
  locale: string;
  plan_id: PlanId;
  project_id: string;
  domain: string;
  score: StoredScore | null;
  previous: StoredScore | null;
  new_recommendations: number;
  unsubscribe_token: string;
}

/** One score snapshot as JSON; both sides of the comparison read the same columns. */
const SCORE = `json_build_object('value', ss.score, 'low', ss.score_low, 'high', ss.score_high, 'n', ss.score_n, 'formula', ss.formula_version)`;

/**
 * What core is sending right now, with everything its email needs. Only a row core has claimed counts
 * (REQ-12): asked for twice, too late, for someone who left the account or who has unsubscribed meanwhile, there is nothing to send.
 */
async function claimed(id: string): Promise<Row | null> {
  const { rows } = await db.query<Row>(
    `SELECT n.kind, u.email::text AS email, u.interface_locale AS locale, a.plan_id, p.id AS project_id, p.domain,
            (SELECT ${SCORE} FROM score_snapshot ss
              WHERE ss.scan_id = s.id AND ss.account_id = n.account_id
              ORDER BY ss.computed_at DESC LIMIT 1) AS score,
            (SELECT ${SCORE} FROM score_snapshot ss
               JOIN scan before ON before.id = ss.scan_id AND before.account_id = ss.account_id
              WHERE ss.project_id = p.id AND ss.account_id = n.account_id
                AND (before.finished_at, before.id) < (s.finished_at, s.id)
              ORDER BY before.finished_at DESC, before.id DESC, ss.computed_at DESC LIMIT 1) AS previous,
            (SELECT count(*)::int FROM recommendation r
              WHERE r.project_id = p.id AND r.account_id = n.account_id
                AND r.first_scan_id = s.id AND r.status = 'open') AS new_recommendations,
            np.unsubscribe_token
       FROM notification n
       JOIN app_user u ON u.id = n.user_id
       JOIN account a ON a.id = n.account_id
       JOIN account_member m ON m.account_id = n.account_id AND m.user_id = n.user_id
       JOIN notification_preference np ON np.user_id = n.user_id AND np.scan_emails
       JOIN project p ON p.id = n.project_id AND p.account_id = n.account_id
       JOIN scan s ON s.id = n.scan_id AND s.account_id = n.account_id
      WHERE n.id = $1 AND n.status = 'sending' AND n.locked_until > now()`,
    [id],
  );
  return rows[0] ?? null;
}

/** Composes and sends one claimed notification; false when there is nothing to send. Throws when sending failed. */
export async function deliverNotification(id: unknown): Promise<boolean> {
  if (typeof id !== "string" || !UUID.test(id)) return false;
  const row = await claimed(id);
  if (!row || (row.kind !== "scan_finished" && row.kind !== "scan_failed")) return false;
  const locale = isAppLocale(row.locale) ? row.locale : routing.defaultLocale;
  const unsubscribe = `token=${row.unsubscribe_token}`;
  const message = await scanEmail(
    {
      kind: row.kind,
      domain: row.domain,
      url: `${siteUrl()}/${locale}/projects/${row.project_id}`,
      unsubscribeUrl: `${siteUrl()}/${locale}/unsubscribe?${unsubscribe}`,
      planId: row.plan_id,
      score: row.score,
      previous: row.previous,
      newRecommendations: row.new_recommendations,
    },
    locale,
  );
  await sendEmail(row.email, message, `[notification] ${row.kind} ${row.email} (${locale}) ${message.subject}`, {
    idempotencyKey: id,
    // RFC 8058: the mail client's own unsubscribe button posts here, without opening a page.
    headers: {
      "List-Unsubscribe": `<${siteUrl()}/api/notifications/unsubscribe?${unsubscribe}>`,
      "List-Unsubscribe-Post": "List-Unsubscribe=One-Click",
    },
  });
  return true;
}

/** Whether this user gets scan emails; on until they say otherwise (REQ-7). */
export async function wantsScanEmails(userId: string): Promise<boolean> {
  const { rows } = await db.query<{ scan_emails: boolean }>("SELECT scan_emails FROM notification_preference WHERE user_id = $1", [userId]);
  return rows[0]?.scan_emails ?? true;
}

/** Turns scan emails off for the owner of an unsubscribe token; false when the token opens nothing (REQ-8). */
export async function unsubscribeFromScans(token: unknown): Promise<boolean> {
  if (typeof token !== "string" || !UUID.test(token)) return false;
  const { rows } = await db.query<{ user_id: string }>("SELECT user_id FROM notification_preference WHERE unsubscribe_token = $1", [token]);
  const core = rows[0] && (await coreForUser(rows[0].user_id));
  if (!core) return false;
  const { response } = await core.PATCH("/v1/users/me/notifications", { body: { scanEmails: false } });
  if (!response.ok) throw new Error(`core refused the unsubscribe: HTTP ${response.status}`);
  return true;
}
