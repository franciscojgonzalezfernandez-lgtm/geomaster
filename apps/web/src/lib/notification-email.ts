import { getPlan, type PlanId } from "@geomaster/plans";
import { createTranslator } from "next-intl";

import { loadMessages } from "@/i18n/messages";
import type { AppLocale } from "@/i18n/routing";

import { emailHtml, emailParagraph, escapeHtml, type EmailMessage } from "./email";
import { MIN_ANSWERS } from "./ranges";

/** A stored score: `n` answers behind it, and the formula version it was computed with. */
export interface StoredScore {
  value: number | null;
  low: number | null;
  high: number | null;
  n: number;
  formula: string;
}

/** What a reader can turn off on its own (REQ-7, REQ-8). */
export type EmailKind = "scan" | "weekly";

export interface ScanEmailFacts {
  kind: "scan_finished" | "scan_failed";
  domain: string;
  url: string;
  /** Page that turns these emails off (REQ-8). */
  unsubscribeUrl: string;
  planId: PlanId;
  score: StoredScore | null;
  previous: StoredScore | null;
  newRecommendations: number;
}

const round1 = (x: number) => Math.round(x * 10) / 10;

const usable = (s: StoredScore | null): s is StoredScore & { value: number; low: number; high: number } =>
  s !== null && s.n >= MIN_ANSWERS && s.value !== null && s.low !== null && s.high !== null;

/**
 * Points gained or lost since the previous scan, from the rounded numbers the dashboard shows; null
 * where the plan has no history or both scores cannot be compared (notifications REQ-3).
 */
export function scoreChange(f: Pick<ScanEmailFacts, "planId" | "score" | "previous">): number | null {
  if (getPlan(f.planId).historyMonths === 0) return null;
  if (!usable(f.score) || !usable(f.previous) || f.score.formula !== f.previous.formula) return null;
  return round1(round1(f.score.value) - round1(f.previous.value));
}

const formatNumber = (locale: AppLocale) => (x: number, signDisplay?: "exceptZero") =>
  new Intl.NumberFormat(locale, { maximumFractionDigits: 1, signDisplay }).format(x);

/** The scan emails (notifications REQ-2, REQ-4, REQ-6): subject, HTML and plain text in one language. */
export async function scanEmail(f: ScanEmailFacts, locale: AppLocale): Promise<EmailMessage> {
  const t = createTranslator({ locale, messages: await loadMessages(locale), namespace: "Email" });
  const { domain, url } = f;
  const note = t("scanNote");
  const noteLink = { label: t("unsubscribe"), url: f.unsubscribeUrl };
  const footer = `${note} ${noteLink.label}: ${noteLink.url}`;
  if (f.kind === "scan_failed") {
    const heading = t("failedHeading", { domain });
    const body = t("failedBody");
    return {
      subject: t("failedSubject", { domain }),
      html: emailHtml(locale, { heading, body: emailParagraph(body), button: { label: t("failedButton"), url }, note, noteLink }),
      text: `${heading}\n\n${body}\n\n${url}\n\n${footer}`,
    };
  }

  const number = formatNumber(locale);
  const heading = t("scanHeading", { domain });
  const visible = getPlan(f.planId).recommendationsVisible ?? Infinity;
  const recommendations = t("scanRecommendations", { count: Math.min(f.newRecommendations, visible) });
  const button = { label: t("scanButton"), url };

  if (!usable(f.score)) {
    const insufficient = t("scanInsufficient", { min: MIN_ANSWERS });
    return {
      subject: t("scanSubjectNoScore", { domain }),
      html: emailHtml(locale, { heading, body: emailParagraph(insufficient) + emailParagraph(recommendations), button, note, noteLink }),
      text: `${heading}\n\n${insufficient}\n\n${recommendations}\n\n${url}\n\n${footer}`,
    };
  }

  const score = number(f.score.value);
  const range = t("scanRange", { low: number(f.score.low), high: number(f.score.high) });
  const change = scoreChange(f);
  const changeLine =
    change === null ? null : change === 0 ? t("scanNoChange") : t("scanChange", { change: number(change, "exceptZero") });
  const small = (s: string) => `<p style="margin:0 0 4px;font-size:14px;color:#4f6c78">${escapeHtml(s)}</p>`;
  const body = `<div style="margin:0 0 20px;padding:16px;background:#eef4f6;border-radius:8px">
${small(t("scanScore"))}
<p style="margin:0 0 4px;font-size:40px;line-height:1.1;font-weight:700">${escapeHtml(score)}</p>
${small(range)}${changeLine ? `\n<p style="margin:8px 0 0;font-size:15px;font-weight:600">${escapeHtml(changeLine)}</p>` : ""}
</div>
${emailParagraph(recommendations)}`;
  return {
    subject: t("scanSubject", { domain, score }),
    html: emailHtml(locale, { heading, body, button, note, noteLink }),
    text: [heading, `${t("scanScore")}: ${score}\n${range}${changeLine ? `\n${changeLine}` : ""}`, recommendations, url, footer].join("\n\n"),
  };
}

export interface WeeklyProject {
  domain: string;
  url: string;
  score: StoredScore | null;
  previous: StoredScore | null;
  /** Whether the score is from a scan of the last 7 days. */
  fresh: boolean;
}

/** The weekly summary (notifications REQ-5): every active project's score, range and change. */
export async function weeklyEmail(
  f: { planId: PlanId; projects: WeeklyProject[]; url: string; unsubscribeUrl: string },
  locale: AppLocale,
): Promise<EmailMessage> {
  const t = createTranslator({ locale, messages: await loadMessages(locale), namespace: "Email" });
  const number = formatNumber(locale);
  const projects = f.projects.map((p) => {
    if (!usable(p.score)) return { ...p, value: null, details: [t("weeklyNoScore")] };
    const change = scoreChange({ planId: f.planId, score: p.score, previous: p.previous });
    const news = !p.fresh
      ? t("weeklyNoScan")
      : change === null
        ? null
        : change === 0
          ? t("scanNoChange")
          : t("scanChange", { change: number(change, "exceptZero") });
    const range = t("scanRange", { low: number(p.score.low), high: number(p.score.high) });
    return { ...p, value: number(p.score.value), details: news ? [range, news] : [range] };
  });
  const heading = t("weeklyHeading");
  const intro = t("weeklyIntro", { count: projects.length });
  const note = t("weeklyNote");
  const noteLink = { label: t("unsubscribe"), url: f.unsubscribeUrl };
  const rows = projects.map(
    (p) => `<tr>
<td style="padding:12px 12px 12px 0;border-top:1px solid #d3dfe4;vertical-align:top"><a href="${escapeHtml(p.url)}" style="color:#0a6e99;font-weight:600;word-break:break-word">${escapeHtml(p.domain)}</a>
${p.details.map((d) => `<div style="margin-top:4px;font-size:13px;color:#4f6c78">${escapeHtml(d)}</div>`).join("\n")}</td>
<td style="padding:12px 0;border-top:1px solid #d3dfe4;vertical-align:top;text-align:right;font-size:24px;line-height:1.1;font-weight:700">${escapeHtml(p.value ?? "–")}</td>
</tr>`,
  );
  const body = `${emailParagraph(intro)}
<table role="presentation" width="100%" style="border-collapse:collapse;margin:0 0 20px">
${rows.join("\n")}
</table>`;
  const list = projects.map((p) => [p.value ? `${p.domain}: ${p.value}` : p.domain, ...p.details].join("\n"));
  return {
    subject: t("weeklySubject", { count: projects.length }),
    html: emailHtml(locale, { heading, body, button: { label: t("weeklyButton"), url: f.url }, note, noteLink }),
    text: [heading, intro, ...list, f.url, `${note} ${noteLink.label}: ${noteLink.url}`].join("\n\n"),
  };
}
