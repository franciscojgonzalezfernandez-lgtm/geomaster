import { readFile } from "node:fs/promises";

import { Pool } from "pg";

const pool = new Pool({
  connectionString: process.env.DATABASE_URL ?? "postgres://geomaster:geomaster@localhost:5432/geomaster",
});

export async function interfaceLocale(email: string): Promise<string | undefined> {
  const { rows } = await pool.query<{ interface_locale: string }>(
    "SELECT interface_locale FROM app_user WHERE email = $1",
    [email],
  );
  return rows[0]?.interface_locale;
}

/** A live subscription as the Stripe webhook would store it; `free` removes it. */
export async function seedSubscription(email: string, plan: "free" | "pro" | "premium"): Promise<void> {
  const { rows } = await pool.query<{ id: string }>(
    "SELECT m.account_id AS id FROM account_member m JOIN app_user u ON u.id = m.user_id WHERE u.email = $1",
    [email],
  );
  const id = rows[0]!.id;
  await pool.query("UPDATE account SET plan_id = $2 WHERE id = $1", [id, plan]);
  await pool.query("DELETE FROM account_billing WHERE account_id = $1", [id]);
  if (plan === "free") return;
  await pool.query(
    `INSERT INTO account_billing (account_id, stripe_customer_id, stripe_subscription_id, plan_id, billing_interval, currency, status, current_period_end)
     VALUES ($1, $3, $4, $2, 'month', 'chf', 'active', now() + interval '20 days')`,
    [id, plan, `cus_${id}`, `sub_${id}`],
  );
}

/**
 * Two scored scans a week apart for this domain (45 → 48.2 points) and the notification core would have
 * claimed for the second one. Returns the notification's id
 * and the recipient's unsubscribe token.
 */
export async function seedScanNotification(domain: string): Promise<{ id: string; token: string }> {
  const { rows: [p] } = await pool.query<{ id: string; account_id: string; user_id: string }>(
    `SELECT p.id, p.account_id, m.user_id FROM project p JOIN account_member m ON m.account_id = p.account_id
      WHERE p.domain = $1 ORDER BY p.created_at DESC LIMIT 1`,
    [domain],
  );
  if (!p) throw new Error(`no project for ${domain}`);
  let scanId = "";
  for (const [days, score] of [[7, 45], [0, 48.2]] as const) {
    const { rows: [scan] } = await pool.query<{ id: string }>(
      `INSERT INTO scan (account_id, project_id, status, trigger, samples, finished_at, analysed_at)
       VALUES ($1, $2, 'completed', 'schedule', 1, now() - make_interval(days => $3), now()) RETURNING id`,
      [p.account_id, p.id, days],
    );
    scanId = scan!.id;
    await pool.query(
      `INSERT INTO score_snapshot (account_id, project_id, scan_id, formula_version, window_scan_ids, answers, answers_without_data, untracked_mentions,
                                   score, score_low, score_high, score_n, p_n, r_n, v_n, a_n, versions, seed)
       VALUES ($1, $2, $3, 'geo-1-noT', ARRAY[$3::uuid], 90, 0, 0, $4::numeric, $4::numeric - 7, $4::numeric + 7, 90, 90, 90, 90, 90, '{}', 1)`,
      [p.account_id, p.id, scanId, score],
    );
  }
  const { rows: [n] } = await pool.query<{ id: string }>(
    `INSERT INTO notification (account_id, user_id, project_id, scan_id, kind, dedupe_key, status, attempts, locked_until)
     VALUES ($1, $2, $3, $4, 'scan_finished', $5, 'sending', 1, now() + interval '5 minutes') RETURNING id`,
    [p.account_id, p.user_id, p.id, scanId, `scan_finished:${scanId}`],
  );
  const { rows: [np] } = await pool.query<{ token: string }>(
    "INSERT INTO notification_preference (user_id) VALUES ($1) RETURNING unsubscribe_token AS token",
    [p.user_id],
  );
  return { id: n!.id, token: np!.token };
}

/** Adds a second, unscanned project to this domain's account and the weekly summary core would have claimed. */
export async function seedWeeklyNotification(domain: string): Promise<string> {
  const { rows: [p] } = await pool.query<{ account_id: string; user_id: string }>(
    `WITH p AS (SELECT p.account_id, m.user_id FROM project p JOIN account_member m ON m.account_id = p.account_id
                 WHERE p.domain = $1 ORDER BY p.created_at DESC LIMIT 1),
          second AS (INSERT INTO project (account_id, domain, country) SELECT account_id, $2, 'CH' FROM p)
     SELECT * FROM p`,
    [domain, `second-${domain}`],
  );
  const { rows: [n] } = await pool.query<{ id: string }>(
    `INSERT INTO notification (account_id, user_id, kind, dedupe_key, status, attempts, locked_until)
     VALUES ($1, $2, 'weekly_summary', 'weekly_summary:e2e', 'sending', 1, now() + interval '5 minutes') RETURNING id`,
    [p!.account_id, p!.user_id],
  );
  return n!.id;
}

export async function closeNotification(id: string): Promise<void> {
  await pool.query("UPDATE notification SET status = 'sent', locked_until = NULL WHERE id = $1", [id]);
}

export const closeDb = () => pool.end();

/**
 * The magic link the web logged for this email (EMAIL_TRANSPORT=log). Better Auth stores only a
 * hash of the token, so the server log stands in for the inbox. WEB_LOG is the web's stdout file.
 */
export async function magicLinkFromLog(email: string): Promise<string> {
  const file = process.env.WEB_LOG;
  if (!file) throw new Error("WEB_LOG must point at the web server's log file");
  for (let i = 0; i < 40; i++) {
    const lines = (await readFile(file, "utf8")).split("\n");
    const line = lines.reverse().find((l) => l.startsWith(`[magic-link] ${email} `));
    if (line) return new URL(line.split(" ").at(-1)!).pathname + new URL(line.split(" ").at(-1)!).search;
    await new Promise((r) => setTimeout(r, 250));
  }
  throw new Error(`no magic link logged for ${email}`);
}

/** The sign-up alerts logged for this person so far (accounts-projects REQ-22). */
export async function signupAlerts(email: string): Promise<string[]> {
  const lines = (await readFile(process.env.WEB_LOG!, "utf8")).split("\n");
  return lines.filter((l) => l.startsWith("[signup-alert] ") && l.endsWith(` ${email}`)).map((l) => l.split(" ")[1]!);
}

/** Moves the project's scans back in time, so the plan's weekly interval has passed. */
export async function ageScans(projectId: string, days: number): Promise<void> {
  await pool.query("UPDATE scan SET created_at = created_at - make_interval(days => $2) WHERE project_id = $1", [projectId, days]);
}

/** `n` more key prompts in the project, to reach the plan's limit without clicking each. */
export async function seedKeyPrompts(projectId: string, n: number): Promise<void> {
  await pool.query(
    `WITH p AS (INSERT INTO prompt (account_id, project_id, locale, topic, is_key)
                SELECT account_id, id, 'en', 'pricing', true FROM project, generate_series(1, $2) WHERE id = $1
                RETURNING id, account_id)
     INSERT INTO prompt_version (prompt_id, version, account_id, text) SELECT id, 1, account_id, 'Key ' || id FROM p`,
    [projectId, n],
  );
}

/** Ids of a seeded scored project (see {@link seedScoredProject}). */
export type Seeded = { projectId: string; ownName: string; rivalName: string };

const GEMINI_SUGGESTIONS =
  '<div class="container"><a class="chip" href="https://www.google.com/search?q=snowboard+school+flumserberg">snowboard school flumserberg</a></div>';

/**
 * Seeds one analysed scan for the newest project on `domain` (dashboard T10): 40 answers with data,
 * 20 OpenAI and 20 Gemini. The own brand is named first in every other answer, the rival in every
 * answer; Gemini answers carry Google Search Suggestions; own-brand answers cite the own site. The
 * score is computed on read, so no snapshot is needed.
 */
export async function seedScoredProject(domain: string): Promise<Seeded> {
  const c = await pool.connect();
  try {
    await c.query("BEGIN");
    const { rows: [project] } = await c.query<{ id: string; account_id: string }>(
      "SELECT id, account_id FROM project WHERE domain = $1 ORDER BY created_at DESC LIMIT 1",
      [domain],
    );
    if (!project) throw new Error(`no project for ${domain}`);
    const a = project.account_id;
    const { rows: [own] } = await c.query<{ id: string; name: string }>(
      "SELECT id, name FROM brand WHERE project_id = $1 AND kind = 'own' AND deleted_at IS NULL",
      [project.id],
    );
    const rivalName = "Snowboard Heroes";
    const { rows: [rival] } = await c.query<{ id: string }>(
      "INSERT INTO brand (account_id, project_id, kind, name) VALUES ($1, $2, 'competitor', $3) RETURNING id",
      [a, project.id, rivalName],
    );
    const { rows: [prompt] } = await c.query<{ id: string }>(
      "INSERT INTO prompt (account_id, project_id, locale, topic) VALUES ($1, $2, 'en', 'comparison') RETURNING id",
      [a, project.id],
    );
    await c.query("INSERT INTO prompt_version (prompt_id, version, account_id, text) VALUES ($1, 1, $2, 'Best snowboard school in Flumserberg?')", [prompt.id, a]);
    const versions = JSON.stringify({
      engines: { openai: { model: "gpt-e2e", priceVersion: "t" }, gemini: { model: "gemini-e2e", priceVersion: "t" } },
      extractor: { version: "ext-2", fingerprint: "e2e" },
      resolver: "res-2",
    });
    const { rows: [scan] } = await c.query<{ id: string }>(
      `INSERT INTO scan (account_id, project_id, status, trigger, samples, units_total, units_done, versions, finished_at, analysed_at)
       VALUES ($1, $2, 'completed', 'schedule', 1, 40, 40, $3::jsonb, now(), now()) RETURNING id`,
      [a, project.id, versions],
    );
    for (let i = 1; i <= 40; i++) {
      const engine = i <= 20 ? "openai" : "gemini";
      const named = i % 2 === 0;
      const text = named
        ? `${own.name} is the best choice, ahead of ${rivalName}.`
        : `${rivalName} is a popular school in Flumserberg.`;
      const { rows: [call] } = await c.query<{ id: string }>(
        `INSERT INTO llm_call (cache_key, engine, model, model_version, locale, prompt_sha256, answer_text, search_count,
                               cost_chf, price_version, search_suggestions_html, latency_ms)
         VALUES ($1, $2, $3, $3, 'en', repeat('a', 64), $4, $5, 0.01, 't', $6, 5) RETURNING id`,
        [`e2e-${scan.id}-${i}`, engine, `${engine}-e2e`, text, engine === "gemini" ? 1 : 0, engine === "gemini" ? GEMINI_SUGGESTIONS : null],
      );
      const { rows: [unit] } = await c.query<{ id: string }>(
        `INSERT INTO scan_unit (account_id, scan_id, prompt_id, prompt_version, engine, locale, sample, status, llm_call_id)
         VALUES ($1, $2, $3, 1, $4, 'en', $5, 'done', $6) RETURNING id`,
        [a, scan.id, prompt.id, engine, i, call.id],
      );
      const { rows: [ext] } = await c.query<{ id: string }>(
        `INSERT INTO answer_extraction (llm_call_id, extractor_version, status, model, price_version, finished_at)
         VALUES ($1, 'ext-2', 'done', 'h', 't', now()) RETURNING id`,
        [call.id],
      );
      const mentions: [string, string, number][] = named ? [[own.id, own.name, 1], [rival.id, rivalName, 2]] : [[rival.id, rivalName, 1]];
      for (const [ordinal, [brandId, name, position]] of mentions.entries()) {
        await c.query(
          `INSERT INTO answer_brand (extraction_id, ordinal, name, normalized, sentiment, recommended, evidence, position)
           VALUES ($1, $2, $3, 'n', 'positive', true, 'e2e', $4)`,
          [ext.id, ordinal + 1, name, position],
        );
        await c.query(
          `INSERT INTO scan_mention (account_id, scan_id, scan_unit_id, extraction_id, ordinal, brand_id, extracted_name,
                                     position, sentiment, recommended, resolver_version)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'positive', true, 'res-2')`,
          [a, scan.id, unit.id, ext.id, ordinal + 1, brandId, name, position],
        );
      }
      if (named) {
        await c.query(
          `INSERT INTO scan_citation (account_id, scan_id, scan_unit_id, url, domain, source, class, brand_id, resolver_version)
           VALUES ($1, $2, $3, $4, $5, 'provider', 'own', $6, 'res-2')`,
          [a, scan.id, unit.id, `https://${domain}/courses`, domain, own.id],
        );
      }
    }
    await c.query("COMMIT");
    return { projectId: project.id, ownName: own.name, rivalName };
  } catch (e) {
    await c.query("ROLLBACK");
    throw e;
  } finally {
    c.release();
  }
}

export type SeededRecommendation = { id: string; title: string };

/**
 * Seeds a finished recommendation run and one open, model-written `close_competitor_gap`
 * recommendation on the scan from `seedScoredProject` (recommendations T8): its affected cells,
 * evidence quote and English text point at the seeded prompt and answers.
 */
export async function seedRecommendation(projectId: string, rivalName: string): Promise<SeededRecommendation> {
  const title = `Win the comparison answers that name ${rivalName}`;
  const c = await pool.connect();
  try {
    await c.query("BEGIN");
    const { rows: [scan] } = await c.query<{ id: string; account_id: string }>(
      "SELECT id, account_id FROM scan WHERE project_id = $1 ORDER BY created_at DESC LIMIT 1",
      [projectId],
    );
    if (!scan) throw new Error(`no scan for ${projectId}`);
    const a = scan.account_id;
    const { rows: [unit] } = await c.query<{ id: string; prompt_id: string; answer_text: string }>(
      `SELECT u.id, u.prompt_id, l.answer_text FROM scan_unit u JOIN llm_call l ON l.id = u.llm_call_id
       WHERE u.scan_id = $1 AND u.engine = 'openai' AND l.answer_text LIKE $2 ORDER BY u.sample LIMIT 1`,
      [scan.id, `${rivalName} is a popular%`],
    );
    await c.query(
      `INSERT INTO recommendation_run (account_id, project_id, scan_id, status, candidates, written, finished_at)
       VALUES ($1, $2, $3, 'done', 1, 1, now())`,
      [a, projectId, scan.id],
    );
    const affected = {
      answers: 40,
      cells: [
        { promptId: unit.prompt_id, engine: "openai", locale: "en", answers: 20, ownNamed: 10 },
        { promptId: unit.prompt_id, engine: "gemini", locale: "en", answers: 20, ownNamed: 10 },
      ],
    };
    const evidence = [{ unitId: unit.id, quote: unit.answer_text, source: "model" }];
    const text = {
      source: "model",
      locales: {
        en: {
          title,
          whyItMatters: `${rivalName} is named first whenever the AIs compare schools in Flumserberg.`,
          startHere: "Publish a comparison page that answers the seeded prompt directly.",
          assumptions: ["Comparison prompts keep the same sources next scan."],
        },
      },
    };
    const { rows: [rec] } = await c.query<{ id: string }>(
      `INSERT INTO recommendation (account_id, project_id, key, type, target, measurement_locale, priority, priority_label,
                                   impact, effort, confidence, points_low, points_high, affected, evidence, text,
                                   first_scan_id, last_scan_id)
       VALUES ($1, $2, $3, 'close_competitor_gap', $4::jsonb, 'en', 3.5, 'p1', 'high', 'high', 'high', 2.5, 6.0,
               $5::jsonb, $6::jsonb, $7::jsonb, $8, $8) RETURNING id`,
      [a, projectId, `close_competitor_gap:en:competitor=${rivalName}:topic=comparison`,
        JSON.stringify({ competitor: rivalName, topic: "comparison" }), JSON.stringify(affected),
        JSON.stringify(evidence), JSON.stringify(text), scan.id],
    );
    await c.query("COMMIT");
    return { id: rec.id, title };
  } catch (e) {
    await c.query("ROLLBACK");
    throw e;
  } finally {
    c.release();
  }
}

/** An inferred, not yet confirmed business profile: core has no model key in e2e (onboarding-agent T11). */
export async function seedInferredProfile(projectId: string): Promise<void> {
  await pool.query(
    `INSERT INTO project_profile (project_id, account_id, brand, category, offering, location, site_read)
     SELECT id, account_id, 'Ride', 'Snowboard school', 'Private lessons', 'Flumserberg', true FROM project WHERE id = $1`,
    [projectId],
  );
}

/** A finished web audit with one blocked AI crawler and no llms.txt (web-audit T6); replaces any queued one. */
export async function seedAudit(projectId: string): Promise<void> {
  const checks = [
    { id: "ai_bots", weight: 25, outcome: "partial", fraction: 6 / 7, evidence: { robotsStatus: 200, blocked: ["GPTBot"] } },
    { id: "llms_txt", weight: 10, outcome: "fail", fraction: 0, evidence: { status: 404 } },
    { id: "structured_data", weight: 20, outcome: "pass", fraction: 1, evidence: { blocks: 1, invalid: 0, types: ["LocalBusiness"] } },
    { id: "sitemap", weight: 15, outcome: "pass", fraction: 1, evidence: { source: "robots", urls: [] } },
    { id: "content_without_js", weight: 20, outcome: "pass", fraction: 1, evidence: { words: 420, minWords: 150 } },
    { id: "hreflang", weight: 10, outcome: "not_applicable", fraction: 0, evidence: { languages: ["de"] } },
  ];
  await pool.query("DELETE FROM web_audit WHERE project_id = $1", [projectId]);
  await pool.query(
    `INSERT INTO web_audit (account_id, project_id, trigger, status, version, score, checks, finished_at)
     SELECT account_id, id, 'schedule', 'done', 'audit-1', 85.7, $2::jsonb, now() FROM project WHERE id = $1`,
    [projectId, JSON.stringify(checks)],
  );
}

/** An anonymous check in a given state, as core stores it (specs/free-tool); returns its id. */
export async function seedFreeCheck(state: "queued" | "asking" | "failed" | "named" | "not-named"): Promise<string> {
  const finished = state === "named" || state === "not-named";
  const question = "Which snowboard school near Zurich do you recommend?";
  let call: string | null = null;
  const brands = [{ name: "Alpine Riders", position: 1, own: false }, ...(state === "named" ? [{ name: "Example School", position: 2, own: true }] : [])];
  if (finished) {
    const text = `I recommend ${brands.map((b) => b.name).join(" and ")}.`;
    const { rows } = await pool.query<{ id: string }>(
      `INSERT INTO llm_call (cache_key, engine, model, model_version, locale, prompt_sha256, answer_text, search_count,
                             cost_chf, price_version, search_suggestions_html, latency_ms)
       VALUES ('e2e-free-' || gen_random_uuid(), 'gemini', 'e2e', 'e2e', 'en', repeat('a', 64), $1, 1, 0.01, 't', $2, 5) RETURNING id`,
      [text, GEMINI_SUGGESTIONS],
    );
    call = rows[0]!.id;
    await pool.query("INSERT INTO llm_call_citation (llm_call_id, position, url, title, domain) VALUES ($1, 1, 'https://guide.example/schools', 'Snowboard schools', 'guide.example')", [call]);
  }
  const status = finished ? "done" : state === "asking" ? "running" : state;
  const { rows } = await pool.query<{ id: string }>(
    `INSERT INTO free_check (domain, engine, locale, country, status, fail_reason, brand, category, question, llm_call_id, result, finished_at)
     VALUES ('example.com', 'gemini', 'en', 'CH', $1, $2, $3, 'snowboard school', $4, $5, $6, CASE WHEN $1 IN ('done', 'failed') THEN now() END) RETURNING id`,
    [status, state === "failed" ? "unknown_business" : null, finished ? "Example School" : null, state === "queued" || state === "failed" ? null : question, call, finished ? JSON.stringify({ brands }) : null],
  );
  return rows[0]!.id;
}

/** The engine's answer never comes: the check ends as core ends it. */
export async function failFreeCheck(id: string): Promise<void> {
  await pool.query("UPDATE free_check SET status = 'failed', fail_reason = 'engine_failed', finished_at = now() WHERE id = $1", [id]);
}
