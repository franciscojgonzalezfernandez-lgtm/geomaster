import "server-only";

import { createTranslator } from "next-intl";

import { loadMessages } from "@/i18n/messages";
import type { AppLocale } from "@/i18n/routing";
import { emailHtml, emailParagraph, sendEmail, type EmailMessage } from "@/lib/email";
import { afterResponse, digest } from "@/lib/signup-alert";
import { siteUrl } from "@/lib/site";

import { fetchCheck, type FreeCheck } from "./check";
import { CHECK_ENGINES } from "./engines";
import { verdict } from "./result";

const EVERY_MS = 5_000;
/** Longer than core's own limit of 90 s; the landing's `maxDuration` leaves room to send. */
const GIVE_UP_MS = 120_000;

export interface ResultRecipient {
  email: string;
  locale: AppLocale;
  checkId: string;
}

/**
 * The finished check as an email (free-tool REQ-15). The literal answer is left to the page: a Gemini answer
 * may only be shown together with Google's search suggestions (FR-SCN-07).
 */
export async function checkResultEmail(check: FreeCheck, to: Pick<ResultRecipient, "locale" | "checkId">, base: string): Promise<EmailMessage> {
  const { locale } = to;
  const messages = await loadMessages(locale);
  const t = createTranslator({ locale, messages, namespace: "Email" });
  const r = createTranslator({ locale, messages, namespace: "FreeTool.result" });
  const tool = createTranslator({ locale, messages, namespace: "FreeTool" });
  const engine = CHECK_ENGINES.find((e) => e.id === check.engine)?.name ?? "";
  const { brand, position, total } = verdict(check);
  const heading = r(position === null ? "notNamed" : "named", { engine, brand });
  const names = (check.brands ?? []).map((b) => b.name).join(", ");
  const lines = [
    position === null ? r("others", { count: total }) : r("position", { position, total }),
    t("checkResultQuestion", { question: check.question ?? "" }),
    ...(names ? [t("checkResultBrands", { brands: names })] : []),
    `${tool("sampleTitle")}. ${tool("sampleBody")}`,
  ];
  const url = `${base}/${locale}/check/result/${to.checkId}`;
  const note = t("checkResultNote");
  return {
    subject: t("checkResultSubject", { engine, domain: check.domain ?? "" }),
    html: emailHtml(locale, { heading, body: lines.map(emailParagraph).join(""), button: { label: t("checkResultButton"), url }, note }),
    text: [heading, ...lines, url, note].join("\n\n"),
  };
}

export interface WaitOptions {
  load?: (id: string) => Promise<FreeCheck | "missing" | "error">;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
}

/** The check once it is done; null when it failed, does not exist or takes too long. */
export async function waitForCheck(id: string, options: WaitOptions = {}): Promise<FreeCheck | null> {
  const { load = fetchCheck, sleep = (ms) => new Promise<void>((resolve) => setTimeout(resolve, ms)), now = Date.now } = options;
  const until = now() + GIVE_UP_MS;
  for (;;) {
    const check = await load(id);
    // A passing error is worth another try: the check itself runs on in core.
    if (check === "missing" || (check !== "error" && check.status === "failed")) return null;
    if (check !== "error" && check.status === "done") return check;
    if (now() + EVERY_MS > until) return null;
    await sleep(EVERY_MS);
  }
}

/** Sends the visitor their result once, after the response; the address is not stored. */
export function emailCheckResult(to: ResultRecipient): void {
  afterResponse(async () => {
    const check = await waitForCheck(to.checkId);
    if (!check) return console.warn(`[free-check-result] ${to.checkId} did not finish: no email`);
    await sendEmail(to.email, await checkResultEmail(check, to, siteUrl()), `[free-check-result] ${to.checkId} ${to.email}`, { idempotencyKey: `free-check-result/${to.checkId}/${digest(to.email)}` });
  });
}
