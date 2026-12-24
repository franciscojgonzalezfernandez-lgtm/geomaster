import "server-only";

import type { PlanId } from "@geomaster/plans";

import { isAppLocale, routing, type AppLocale } from "@/i18n/routing";

import { db } from "./db";
import { coreForUser } from "./core";
import { sendEmail, type EmailMessage } from "./email";
import { scanEmail, weeklyEmail, type EmailKind, type StoredScore } from "./notification-email";
import { siteUrl } from "./site";

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

interface Row {
  kind: "scan_finished" | "scan_failed" | "weekly_summary";
  email: string;
  locale: string;
  account_id: string;
  plan_id: PlanId;
  project_id: string | null;
  scan_id: string | null;
  unsubscribe_token: string;
}

/** One score snapshot as JSON; both sides of the comparison read the same columns. */
const SCORE = `json_build_object('value', ss.score, 'low', ss.score_low, 'high', ss.score_high, 'n', ss.score_n, 'formula', ss.formula_version)`;

/** The score of the scan before `s`, within the same project and account. */
const PREVIOUS = `(SELECT ${SCORE} FROM score_snapshot ss
               JOIN scan before ON before.id = ss.scan_id AND before.account_id = ss.account_id
              WHERE ss.project_id = s.project_id AND ss.account_id = s.account_id
                AND (before.finished_at, before.id) < (s.finished_at, s.id)
              ORDER BY before.finished_at DESC, before.id DESC, ss.computed_at DESC LIMIT 1)`;

/**
 * Who core is writing to right now. Only a row core has claimed counts (REQ-12): asked for twice, too
 * late, for someone who left the account or who has turned this kind off meanwhile, there is nothing to send.
 */
async function claimed(id: string): Promise<Row | null> {
  const { rows } = await db.query<Row>(
    `SELECT n.kind, u.email::text AS email, u.interface_locale AS locale, n.account_id, a.plan_id, n.project_id, n.scan_id,
            np.unsubscribe_token
       FROM notification n
       JOIN app_user u ON u.id = n.user_id
       JOIN account a ON a.id = n.account_id
       JOIN account_member m ON m.account_id = n.account_id AND m.user_id = n.user_id
       JOIN notification_preference np ON np.user_id = n.user_id
        AND CASE WHEN n.kind = 'weekly_summary' THEN np.weekly_summary ELSE np.scan_emails END
      WHERE n.id = $1 AND n.status = 'sending' AND n.locked_until > now()`,
    [id],
  );
  return rows[0] ?? null;
}

interface ScanRow {
  domain: string;
  score: StoredScore | null;
  previous: StoredScore | null;
  new_recommendations: number;
}

async function scanFacts(accountId: string, scanId: string | null): Promise<ScanRow | null> {
  const { rows } = await db.query<ScanRow>(
    `SELECT p.domain,
            (SELECT ${SCORE} FROM score_snapshot ss
              WHERE ss.scan_id = s.id AND ss.account_id = s.account_id
              ORDER BY ss.computed_at DESC LIMIT 1) AS score,
            ${PREVIOUS} AS previous,
            (SELECT count(*)::int FROM recommendation r
              WHERE r.project_id = s.project_id AND r.account_id = s.account_id
                AND r.first_scan_id = s.id AND r.status = 'open') AS new_recommendations
       FROM scan s
       JOIN project p ON p.id = s.project_id AND p.account_id = s.account_id
      WHERE s.id = $1 AND s.account_id = $2`,
    [scanId, accountId],
  );
  return rows[0] ?? null;
}

interface ProjectRow {
  id: string;
  domain: string;
  score: StoredScore | null;
  previous: StoredScore | null;
  fresh: boolean;
}

/** Every active project with its latest scored scan and the one before (REQ-5). */
async function weeklyFacts(accountId: string): Promise<ProjectRow[]> {
  const { rows } = await db.query<ProjectRow>(
    `SELECT p.id, p.domain, latest.score, latest.previous, coalesce(latest.fresh, false) AS fresh
       FROM project p
       LEFT JOIN LATERAL (
            SELECT ${SCORE} AS score, ${PREVIOUS} AS previous, s.finished_at > now() - interval '7 days' AS fresh
              FROM score_snapshot ss
              JOIN scan s ON s.id = ss.scan_id AND s.account_id = ss.account_id
             WHERE ss.project_id = p.id AND ss.account_id = p.account_id
             ORDER BY s.finished_at DESC, s.id DESC, ss.computed_at DESC LIMIT 1) latest ON true
      WHERE p.account_id = $1 AND p.status = 'active'
      ORDER BY p.domain, p.id`,
    [accountId],
  );
  return rows;
}

const unsubscribeQuery = (token: string, kind: EmailKind) => `token=${token}${kind === "weekly" ? "&kind=weekly" : ""}`;

async function compose(row: Row, locale: AppLocale, unsubscribeUrl: string): Promise<EmailMessage | null> {
  const base = `${siteUrl()}/${locale}/projects`;
  if (row.kind === "weekly_summary") {
    const projects = await weeklyFacts(row.account_id);
    // A project deleted since Monday morning can leave one: its scan emails cover that.
    if (projects.length < 2) return null;
    return weeklyEmail(
      { planId: row.plan_id, projects: projects.map((p) => ({ ...p, url: `${base}/${p.id}` })), url: base, unsubscribeUrl },
      locale,
    );
  }
  const scan = await scanFacts(row.account_id, row.scan_id);
  if (!scan) return null;
  return scanEmail(
    {
      kind: row.kind,
      domain: scan.domain,
      url: `${base}/${row.project_id}`,
      unsubscribeUrl,
      planId: row.plan_id,
      score: scan.score,
      previous: scan.previous,
      newRecommendations: scan.new_recommendations,
    },
    locale,
  );
}

/** Composes and sends one claimed notification; false when there is nothing to send. Throws when sending failed. */
export async function deliverNotification(id: unknown): Promise<boolean> {
  if (typeof id !== "string" || !UUID.test(id)) return false;
  const row = await claimed(id);
  if (!row) return false;
  const locale = isAppLocale(row.locale) ? row.locale : routing.defaultLocale;
  const query = unsubscribeQuery(row.unsubscribe_token, row.kind === "weekly_summary" ? "weekly" : "scan");
  const message = await compose(row, locale, `${siteUrl()}/${locale}/unsubscribe?${query}`);
  if (!message) return false;
  await sendEmail(row.email, message, `[notification] ${row.kind} ${row.email} (${locale}) ${message.subject}`, {
    idempotencyKey: id,
    // RFC 8058: the mail client's own unsubscribe button posts here, without opening a page.
    headers: {
      "List-Unsubscribe": `<${siteUrl()}/api/notifications/unsubscribe?${query}>`,
      "List-Unsubscribe-Post": "List-Unsubscribe=One-Click",
    },
  });
  return true;
}

export interface EmailChoices {
  scanEmails: boolean;
  weeklySummary: boolean;
}

/** Which emails this user gets; each is on until they say otherwise (REQ-7). */
export async function emailChoices(userId: string): Promise<EmailChoices> {
  const { rows } = await db.query<EmailChoices>(
    `SELECT scan_emails AS "scanEmails", weekly_summary AS "weeklySummary" FROM notification_preference WHERE user_id = $1`,
    [userId],
  );
  return rows[0] ?? { scanEmails: true, weeklySummary: true };
}

/** The kind an unsubscribe link names; links without one are from scan emails. */
export const emailKind = (raw: unknown): EmailKind => (raw === "weekly" ? "weekly" : "scan");

/** Turns one kind of email off for the owner of an unsubscribe token; false when the token opens nothing (REQ-8). */
export async function unsubscribeWithToken(token: unknown, kind: EmailKind): Promise<boolean> {
  if (typeof token !== "string" || !UUID.test(token)) return false;
  const { rows } = await db.query<{ user_id: string }>("SELECT user_id FROM notification_preference WHERE unsubscribe_token = $1", [token]);
  const core = rows[0] && (await coreForUser(rows[0].user_id));
  if (!core) return false;
  const body = kind === "weekly" ? { weeklySummary: false } : { scanEmails: false };
  const { response } = await core.PATCH("/v1/users/me/notifications", { body });
  if (!response.ok) throw new Error(`core refused the unsubscribe: HTTP ${response.status}`);
  return true;
}
