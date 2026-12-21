import { getSessionCookie } from "better-auth/cookies";
import { headers } from "next/headers";
import { getTranslations } from "next-intl/server";

import { Link } from "@/i18n/navigation";

/**
 * "Sign in" for visitors, "My projects" for signed-in users (specs/web-design REQ-24). It checks only
 * that the session cookie is present: no database read, so public pages stay cheap and the shell stays
 * prerendered (render it inside Suspense). A stale cookie lands on /projects, which sends to sign-in.
 */
export async function AccountLink({ className, withLead = false }: { className: string; withLead?: boolean }) {
  const [t, h] = await Promise.all([getTranslations("Home"), headers()]);
  if (getSessionCookie(h)) {
    return (
      <Link href="/projects" className={className}>
        {t("myProjects")}
      </Link>
    );
  }
  return (
    <>
      {withLead && <>{t("haveAccount")} </>}
      <Link href="/signin" className={className}>
        {t("cta")}
      </Link>
    </>
  );
}
