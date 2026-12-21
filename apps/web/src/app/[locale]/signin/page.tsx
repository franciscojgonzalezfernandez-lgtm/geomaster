import type { Metadata } from "next";
import { locale as rootLocale } from "next/root-params";
import { connection } from "next/server";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { LocaleSwitcher } from "@/components/locale-switcher";
import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { ThemeToggle } from "@/components/ui/theme-toggle";
import { localeAlternates } from "@/i18n/alternates";
import { Link, redirect } from "@/i18n/navigation";
import { isAppLocale, routing } from "@/i18n/routing";
import { currentLocale } from "@/lib/locale";
import { getSession } from "@/lib/session";

import { SignInForm } from "./sign-in-form";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("SignIn");
  // The title already names GEOMASTER, so it skips the layout's brand suffix.
  return { title: { absolute: t("title") }, alternates: localeAlternates(await currentLocale(), "/signin") };
}

/** Already signed in? Go straight to the projects. Reads cookies, so it streams behind Suspense. */
async function RedirectIfSignedIn() {
  const session = await getSession();
  if (session) {
    const l = await rootLocale();
    redirect({ href: "/projects", locale: isAppLocale(l) ? l : routing.defaultLocale });
  }
  return null;
}

/**
 * The form with Google only where it is configured. Read at request time: on Vercel the Google keys
 * are runtime secrets, so a build-time read prerendered the page without the button while the client
 * rendered it, a hydration error (#418) on every visit.
 */
async function SignInFormWithProviders() {
  await connection();
  const googleEnabled = Boolean(process.env.GOOGLE_CLIENT_ID && process.env.GOOGLE_CLIENT_SECRET);
  return <SignInForm googleEnabled={googleEnabled} />;
}

export default async function SignInPage() {
  const t = await getTranslations("SignIn");
  return (
    <main id="main" className={`flex flex-1 items-center justify-center px-4 py-10 ${ui.paper}`}>
      <Suspense fallback={null}>
        <RedirectIfSignedIn />
      </Suspense>
      <div className="flex w-full max-w-sm flex-col gap-6">
        <div className="flex items-center justify-between gap-3">
          <Link href="/" className="text-fg">
            <Logo />
          </Link>
          <div className="flex items-center gap-2">
            <ThemeToggle />
            <LocaleSwitcher />
          </div>
        </div>
        <div className={`${ui.card} flex flex-col gap-6 p-6`}>
          <div className="flex flex-col gap-2">
            <h1 className={ui.h1}>{t("title")}</h1>
            <p className="text-fg-2">{t("subtitle")}</p>
          </div>
          <Suspense fallback={<SignInForm googleEnabled={false} />}>
            <SignInFormWithProviders />
          </Suspense>
        </div>
      </div>
    </main>
  );
}
