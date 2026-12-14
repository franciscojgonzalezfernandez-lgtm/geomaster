import type { Metadata } from "next";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { willRenew } from "@/lib/account-settings";
import { coreFor } from "@/lib/core";
import { db } from "@/lib/db";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { SettingsNav } from "../settings-nav";
import { deleteAccount } from "./actions";
import { DeleteAccountForm } from "./delete-account-form";

type SearchParams = Promise<{ error?: string }>;

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("AccountSettings");
  return { title: t("title") };
}

/** Account settings: download or delete everything (specs/accounts-projects T12, REQ-18, REQ-20). */
export default async function AccountPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("AccountSettings");
  return (
    <div className="mx-auto flex w-full max-w-2xl flex-col gap-6">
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
  const [t, format, params, core] = await Promise.all([getTranslations("AccountSettings"), getFormatter(), searchParams, coreFor(session)]);
  const [{ data: account }, { data: billing }] = await Promise.all([core.GET("/v1/account"), core.GET("/v1/billing")]);
  if (!account || !billing) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const { rows } = await db.query<{ role: string }>("SELECT role FROM account_member WHERE account_id = $1 AND user_id = $2", [
    account.id,
    session.user.id,
  ]);
  const email = session.user.email;
  const signedInAs = (
    <p className="text-sm text-fg-2">
      {t("signedInAs")} <strong className="break-all text-fg">{email}</strong>
    </p>
  );
  if (rows[0]?.role !== "owner") {
    return (
      <>
        {signedInAs}
        <p className="text-sm text-fg-3">{t("ownerOnly")}</p>
      </>
    );
  }
  const sub = billing.subscription;
  const paidUntil =
    sub?.cancelAtPeriodEnd && sub.status !== "canceled" && sub.currentPeriodEnd
      ? format.dateTime(new Date(sub.currentPeriodEnd), { dateStyle: "long" })
      : null;

  return (
    <>
      {signedInAs}
      <section aria-labelledby="export-data" className={`${ui.card} flex flex-col items-start gap-3 p-5`}>
        <h2 id="export-data" className={ui.h2}>
          {t("exportTitle")}
        </h2>
        <p className="text-sm text-fg-2">{t("exportBody")}</p>
        {params.error === "export" && (
          <p role="alert" className={ui.error}>
            {t("exportError")}
          </p>
        )}
        {/* A file, not a page: a plain link, so the router neither prefetches nor renders it. */}
        <a href={`/${locale}/settings/account/export`} className={ui.buttonSecondary}>
          {t("exportButton")}
        </a>
      </section>

      <section aria-labelledby="delete-account" className={`${ui.card} flex flex-col items-start gap-3 p-5`}>
        <h2 id="delete-account" className={ui.h2}>
          {t("deleteTitle")}
        </h2>
        <p className="text-sm text-fg-2">{t("deleteBody")}</p>
        <p className="text-sm text-fg-2">{t("deleteKept")}</p>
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
      </section>
    </>
  );
}
