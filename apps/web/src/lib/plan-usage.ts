import "server-only";

import { db } from "./db";
import type { MeasuredLocale, PlanUsage } from "./plan-change";

/** What the account uses now (specs/billing REQ-31). Read-only, one query, every table filtered by account. */
export async function planUsage(accountId: string): Promise<PlanUsage> {
  const { rows } = await db.query<PlanUsage>(
    `WITH p AS (SELECT id FROM project WHERE account_id = $1 AND status <> 'archived')
     SELECT
       (SELECT count(*)::int FROM p) AS projects,
       (SELECT count(*)::int FROM prompt WHERE account_id = $1 AND deleted_at IS NULL) AS prompts,
       (SELECT count(*)::int FROM scan_unit WHERE account_id = $1 AND status = 'done') AS answers,
       (SELECT coalesce(max(n), 0)::int FROM (SELECT count(*) AS n FROM prompt
          WHERE account_id = $1 AND deleted_at IS NULL AND project_id IN (SELECT id FROM p) GROUP BY project_id) x) AS "maxPrompts",
       (SELECT coalesce(max(n), 0)::int FROM (SELECT count(*) AS n FROM brand
          WHERE account_id = $1 AND kind = 'competitor' AND deleted_at IS NULL AND project_id IN (SELECT id FROM p) GROUP BY project_id) x) AS "maxCompetitors",
       (SELECT coalesce(max(n), 0)::int FROM (SELECT count(*) AS n FROM recommendation
          WHERE account_id = $1 AND status IN ('open', 'in_progress') AND project_id IN (SELECT id FROM p) GROUP BY project_id) x) AS "maxOpenRecommendations",
       (SELECT coalesce(json_agg(l), '[]') FROM (SELECT array_agg(locale) AS l FROM project_language
          WHERE project_id IN (SELECT id FROM p) GROUP BY project_id) x) AS languages`,
    [accountId],
  );
  const usage = rows[0];
  return { ...usage, languages: usage.languages as MeasuredLocale[][] };
}
