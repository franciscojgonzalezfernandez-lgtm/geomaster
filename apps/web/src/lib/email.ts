import "server-only";

import { createTranslator } from "next-intl";
import { Resend } from "resend";

import { loadMessages } from "@/i18n/messages";
import { isAppLocale, routing, type AppLocale } from "@/i18n/routing";

/**
 * The sign-in form sends `callbackURL=/<locale>/…`; Better Auth copies it into the magic link,
 * so the email's language follows the page the user signed in from.
 */
export function localeFromMagicLink(url: string): AppLocale {
  try {
    const callback = new URL(url).searchParams.get("callbackURL") ?? "";
    const segment = callback.split("/")[1];
    return isAppLocale(segment) ? segment : routing.defaultLocale;
  } catch {
    return routing.defaultLocale;
  }
}

export const escapeHtml = (s: string) =>
  s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

/**
 * The frame every email shares: wordmark, heading, `body` (ready-made HTML), one button and a small
 * closing line. Light "Prognose" palette (packages/ui/tokens.css) as literal values: mail clients ignore
 * CSS variables and web fonts, so the display face falls back to a narrow system sans.
 */
export function emailHtml(locale: AppLocale, parts: { heading: string; body: string; button: { label: string; url: string }; note?: string; noteLink?: { label: string; url: string } }) {
  const link = parts.noteLink ? ` <a href="${escapeHtml(parts.noteLink.url)}" style="color:#0a6e99">${escapeHtml(parts.noteLink.label)}</a>` : "";
  const note = parts.note ? `\n<p style="margin:0;font-size:13px;line-height:1.5;color:#4f6c78">${escapeHtml(parts.note)}${link}</p>` : "";
  return `<!doctype html><html lang="${locale}"><head><meta charset="utf-8"></head><body style="margin:0;background:#eef4f6;padding:24px 12px">
<div style="font-family:Arial,Helvetica,sans-serif;color:#0a2430;max-width:480px;margin:0 auto;background:#ffffff;border:1px solid #d3dfe4;border-radius:10px;padding:28px 24px">
<p style="margin:0 0 20px;font-family:'Arial Narrow',Arial,sans-serif;font-weight:700;font-size:16px;letter-spacing:.08em;color:#0a6e99">GEOMASTER</p>
<h1 style="margin:0 0 12px;font-size:22px;line-height:1.2">${escapeHtml(parts.heading)}</h1>
${parts.body}
<p style="margin:0 0 20px"><a href="${escapeHtml(parts.button.url)}" style="display:inline-block;background:#0a6e99;color:#ffffff;font-weight:600;padding:12px 20px;border-radius:6px;text-decoration:none">${escapeHtml(parts.button.label)}</a></p>${note}
</div>
</body></html>`;
}

export const emailParagraph = (text: string) =>
  `<p style="margin:0 0 20px;line-height:1.5;color:#33515d">${escapeHtml(text)}</p>`;

/** Localized magic-link email (subject, HTML and plain text) in EN, DE, FR or ES (NFR-08). */
export async function magicLinkEmail(url: string, locale: AppLocale) {
  // Route handlers have no [locale] segment, so build the translator from the messages directly.
  const t = createTranslator({ locale, messages: await loadMessages(locale), namespace: "Email" });
  const html = emailHtml(locale, {
    heading: t("magicLinkHeading"),
    body: emailParagraph(t("magicLinkBody")),
    button: { label: t("magicLinkButton"), url },
    note: t("magicLinkIgnore"),
  });
  const text = `${t("magicLinkHeading")}\n\n${t("magicLinkBody")}\n\n${url}\n\n${t("magicLinkIgnore")}`;
  return { subject: t("magicLinkSubject"), html, text };
}

export interface EmailMessage {
  subject: string;
  html: string;
  text: string;
}

/**
 * Sends through Resend (ADR-0014). With `EMAIL_TRANSPORT=log` (local dev and tests) `logLine` goes to the
 * server log instead (refused on Vercel). Deployments require RESEND_API_KEY. With an `idempotencyKey` a
 * repeated send is a success: Resend answers a repeat whose content changed meanwhile with an error, but
 * the first one was accepted.
 */
export async function sendEmail(to: string, message: EmailMessage, logLine: string, options: { idempotencyKey?: string; headers?: Record<string, string> } = {}): Promise<void> {
  if (process.env.EMAIL_TRANSPORT === "log") {
    // Local dev and CI e2e (a production build on localhost) only; never on a Vercel deployment.
    if (process.env.VERCEL_ENV) {
      throw new Error("EMAIL_TRANSPORT=log is not allowed on Vercel deployments");
    }
    console.info(logLine);
    return;
  }
  const apiKey = process.env.RESEND_API_KEY;
  if (!apiKey) {
    throw new Error("RESEND_API_KEY is not set");
  }
  const from = process.env.EMAIL_FROM ?? "GEOMASTER <onboarding@resend.dev>";
  const { subject, html, text } = message;
  const { idempotencyKey, headers } = options;
  const { error } = await new Resend(apiKey).emails.send({ from, to, subject, html, text, headers }, idempotencyKey ? { idempotencyKey } : undefined);
  if (error && !(idempotencyKey && error.name === "invalid_idempotent_request")) {
    throw new Error(`Resend rejected the email: ${error.name}`);
  }
}

/** Magic-link delivery, in the language of the page the user signed in from. */
export async function sendMagicLinkEmail(email: string, url: string): Promise<void> {
  const locale = localeFromMagicLink(url);
  await sendEmail(email, await magicLinkEmail(url, locale), `[magic-link] ${email} (${locale}) ${url}`);
}
