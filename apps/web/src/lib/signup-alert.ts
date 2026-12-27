import "server-only";

import { createHash } from "node:crypto";

import { after } from "next/server";
import { createTranslator } from "next-intl";

import { loadMessages } from "@/i18n/messages";
import { isAppLocale, routing, type AppLocale } from "@/i18n/routing";

import { db } from "./db";
import { emailHtml, emailParagraph, sendEmail, type EmailMessage } from "./email";
import { opsEmails } from "./ops";
import { siteUrl } from "./site";

/** `link_requested`: typed an email, not confirmed yet. `account_created`: the address is proven. */
export type SignupStep = "link_requested" | "account_created";

export interface Signup {
  email: string;
  step: SignupStep;
  locale: AppLocale;
}

/** The operator's email about one new person, in the operator's language (accounts-projects REQ-22). */
export async function signupAlertEmail(signup: Signup, locale: AppLocale, base: string): Promise<EmailMessage> {
  const t = createTranslator({ locale, messages: await loadMessages(locale), namespace: "Email" });
  const { email } = signup;
  const language = new Intl.DisplayNames([locale], { type: "language" }).of(signup.locale) ?? signup.locale;
  const heading = t("signupHeading", { email });
  const status = t(signup.step === "account_created" ? "signupConfirmed" : "signupUnconfirmed");
  const details = t("signupLanguage", { language });
  const url = `${base}/${locale}/ops/costs`;
  return {
    subject: t("signupSubject", { email }),
    html: emailHtml(locale, { heading, body: emailParagraph(status) + emailParagraph(details), button: { label: t("signupButton"), url } }),
    text: `${heading}\n\n${status}\n\n${details}\n\n${url}`,
  };
}

const userLocale = async (email: string): Promise<string | undefined> =>
  (await db.query<{ locale: string | null }>("SELECT interface_locale AS locale FROM app_user WHERE email = $1", [email])).rows[0]?.locale ?? undefined;

/** Someone who already has an account is signing in, not signing up. */
const isKnown = async (email: string) => (await db.query("SELECT 1 FROM app_user WHERE email = $1", [email])).rowCount !== 0;

/**
 * Tells the operators about a new person. Both steps share one idempotency key per person, so somebody who
 * asks for a link (again) and then confirms it causes one email in 24 hours.
 */
export async function sendSignupAlert(signup: Signup): Promise<void> {
  if (signup.step === "link_requested" && (await isKnown(signup.email))) return;
  const operators = opsEmails();
  if (operators.length === 0) console.warn("[signup-alert] OPS_EMAILS is not set: nobody is told about new sign-ups");
  const person = createHash("sha256").update(signup.email.toLowerCase()).digest("hex").slice(0, 32);
  for (const operator of operators) {
    const stored = await userLocale(operator);
    const message = await signupAlertEmail(signup, isAppLocale(stored) ? stored : routing.defaultLocale, siteUrl());
    const recipient = createHash("sha256").update(operator).digest("hex").slice(0, 16);
    await sendEmail(operator, message, `[signup-alert] ${signup.step} ${signup.email}`, { idempotencyKey: `signup/${person}/${recipient}` });
  }
}

/** Sends the alert after the response: a failure is logged and never delays or breaks the sign-in. */
export function alertSignup(signup: Signup): void {
  after(() =>
    sendSignupAlert(signup).catch((e: unknown) => console.error(`[signup-alert] not sent: ${e instanceof Error ? e.message : String(e)}`)),
  );
}
