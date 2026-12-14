import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";

import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("AccountSettings");
  return { title: t("deletedTitle"), robots: { index: false, follow: false } };
}

/** Where account deletion ends; the visitor is signed out (specs/accounts-projects REQ-18). */
export default async function AccountDeletedPage() {
  const t = await getTranslations("AccountSettings");
  return (
    <main id="main" className={`flex flex-1 items-center justify-center px-4 py-10 ${ui.paper}`}>
      <div className="flex w-full max-w-sm flex-col gap-6">
        <Logo />
        <div className={`${ui.card} flex flex-col items-start gap-4 p-6`}>
          <h1 className={ui.h1}>{t("deletedTitle")}</h1>
          <p className="text-fg-2">{t("deletedBody")}</p>
          <Link href="/" className={ui.buttonSecondary}>
            {t("deletedHome")}
          </Link>
        </div>
      </div>
    </main>
  );
}
