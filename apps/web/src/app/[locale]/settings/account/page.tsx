import type { Metadata } from "next";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { DialOffArt, ExportArt } from "@/components/plan-art";
import { STRIPE } from "@/components/ui/badge";
import { Icon, IconTile } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { willRenew } from "@/lib/account-settings";
import { billingContext } from "@/lib/billing-context";
import { currentLocale } from "@/lib/locale";
import { wantsScanEmails } from "@/lib/notifications";
import { planUsage } from "@/lib/plan-usage";
import { requireSession } from "@/lib/session";

import { SettingsNav } from "../settings-nav";
import { deleteAccount } from "./actions";
import { DeleteAccountForm } from "./delete-account-form";
import { EmailChoiceForm } from "./email-choice-form";

type SearchParams = Promise<{ error?: string }>;

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("AccountSettings");
  return { title: t("title") };
}

/** Account settings: download or delete everything (specs/accounts-projects T12, REQ-18, REQ-20). */
export default async function AccountPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("AccountSettings");
  return (
    <div className="mx-auto flex w-full max-w-5xl flex-col gap-6">
      <h1 className={ui.h1}>{t("title")}</h1>
      <SettingsNav current="account" />
      <Suspense fallback={<p role="status">{t("loading")}</p>}>
        <AccountPanel searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function AccountPanel({ searchParams }: { searchParams: SearchParams }) {
  const locale = await currentLocale();
  const session = await requireSession(locale, "/settings/account");
  const [t, tPlan, format, params, context] = await Promise.all([
    getTranslations("AccountSettings"),
    getTranslations("Plans"),
    getFormatter(),
    searchParams,
    billingContext(session),
  ]);
  if (!context) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const { email, createdAt } = session.user;
  const { sub } = context;
  const [usage, scanEmails] = await Promise.all([planUsage(context.accountId), wantsScanEmails(session.user.id)]);
  const emails = (
    <section aria-labelledby="emails" className="flex flex-col items-start gap-4 rounded-md border border-line bg-panel p-5 sm:px-7">
      <h2 id="emails" className={ui.h2}>
        {t("emailsTitle")}
      </h2>
      <EmailChoiceForm scanEmails={scanEmails} />
    </section>
  );
  const profile = (
    <section aria-labelledby="profile" className="flex flex-col gap-6 rounded-md border border-line bg-panel p-5 sm:px-7">
      <div className="flex flex-wrap items-center gap-5">
        <span aria-hidden="true" className="grid size-20 shrink-0 place-items-center rounded-full bg-you/10 text-you font-display text-4xl font-bold">
          {email.charAt(0).toUpperCase()}
        </span>
        <div className="flex min-w-0 flex-1 basis-52 flex-col gap-1">
          <h2 id="profile" className="text-sm text-fg-2">
            {t("signedInAs")}
          </h2>
          <p className="font-display text-2xl leading-tight font-bold break-all sm:text-3xl">{email}</p>
          <p className="text-sm text-fg-3">{t("since", { date: format.dateTime(new Date(createdAt), { dateStyle: "long" }) })}</p>
        </div>
        <Link href="/settings/billing" className={ui.buttonSecondary}>
          <Icon name="card" className="size-4.5" />
          {t("plan", { plan: tPlan(context.planId) })}
        </Link>
      </div>
      <ul className="grid gap-4 border-t border-line pt-5 sm:grid-cols-3">
        {([
          ["domains", "projects", usage.projects],
          ["prompts", "prompts", usage.prompts],
          ["answers", "answers", usage.answers],
        ] as const).map(([icon, key, count]) => (
          <li key={key} className="flex items-center gap-3">
            <IconTile name={icon} className="size-11" />
            <span className="text-xs leading-tight text-fg-2 sm:text-sm">
              {t.rich(`has.${key}`, { count, n: (n) => <strong className="block font-display text-3xl leading-none text-fg">{n}</strong> })}
            </span>
          </li>
        ))}
      </ul>
    </section>
  );
  if (!context.owner) {
    return (
      <>
        {profile}
        {emails}
        <p className="text-sm text-fg-3">{t("ownerOnly")}</p>
      </>
    );
  }
  const paidUntil =
    sub?.cancelAtPeriodEnd && sub.status !== "canceled" && sub.currentPeriodEnd
      ? format.dateTime(new Date(sub.currentPeriodEnd), { dateStyle: "long" })
      : null;

  return (
    <>
      {profile}
      {emails}
      <section aria-labelledby="export-data" className={`grid items-center gap-6 rounded-md border border-line bg-panel p-5 sm:grid-cols-[1fr_auto] sm:px-7 ${STRIPE.you}`}>
        <div className="flex flex-col items-start gap-4">
          <h2 id="export-data" className={ui.h2}>
            {t("exportTitle")}
          </h2>
          <p className="max-w-[40em] text-sm text-fg-2">{t("exportBody")}</p>
          <ul className="grid gap-x-6 gap-y-2 text-sm sm:grid-cols-2">
            {(["prompts", "answers", "history", "card"] as const).map((icon) => (
              <li key={icon} className="flex items-center gap-2.5">
                <IconTile name={icon} className="size-8" />
                {t(`exportItems.${icon}`)}
              </li>
            ))}
          </ul>
          {params.error === "export" && (
            <p role="alert" className={ui.error}>
              {t("exportError")}
            </p>
          )}
          {/* A file, not a page: a plain link, so the router neither prefetches nor renders it. */}
          <a href={`/${locale}/settings/account/export`} className={ui.buttonSecondary}>
            <Icon name="download" className="size-4.5" />
            {t("exportButton")}
          </a>
        </div>
        <ExportArt className="order-first w-40 sm:order-none sm:w-48" />
      </section>

      <section aria-labelledby="delete-account" className={`grid items-center gap-6 rounded-md border border-line bg-panel p-5 sm:grid-cols-[1fr_auto] sm:px-7 ${STRIPE.bad}`}>
        <div className="flex flex-col items-start gap-4">
          <h2 id="delete-account" className={ui.h2}>
            {t("deleteTitle")}
          </h2>
          <p className="flex max-w-[44em] gap-3 text-sm text-fg-2">
            <Icon name="trash" className="size-5 text-bad" />
            {t("deleteBody")}
          </p>
          <p className="flex max-w-[44em] gap-3 text-sm text-fg-2">
            <Icon name="invoice" className="size-5 text-fg-3" />
            {t("deleteKept")}
          </p>
          {willRenew(sub) ? (
            <>
              <p className="text-sm font-medium text-fg">{t("errors.subscription")}</p>
              <Link href="/settings/billing" className={ui.buttonSecondary}>
                {t("toBilling")}
              </Link>
            </>
          ) : (
            <>
              {paidUntil && <p className="text-sm font-medium text-fg">{t("paidUntil", { date: paidUntil })}</p>}
              <DeleteAccountForm action={deleteAccount.bind(null, locale)} email={email} />
            </>
          )}
        </div>
        <DialOffArt className="hidden w-44 sm:block" />
      </section>
    </>
  );
}
