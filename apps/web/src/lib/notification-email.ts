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

  const number = (x: number, signDisplay?: "exceptZero") =>
    new Intl.NumberFormat(locale, { maximumFractionDigits: 1, signDisplay }).format(x);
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
