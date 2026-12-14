import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Link } from "@/i18n/navigation";

import { LocaleSwitcher } from "./locale-switcher";
import { SignOutButton } from "./sign-out-button";
import { Logo } from "./ui/logo";
import { ui } from "./ui/styles";
import { ThemeToggle } from "./ui/theme-toggle";

/** Top bar of the signed-in app (specs/web-design REQ-13). Static: it reads no session, so it stays in the prerendered shell. */
export async function AppHeader() {
  const t = await getTranslations("Nav");
  return (
    <header className="sticky top-0 z-20 border-b border-line bg-rail/90 backdrop-blur">
      <a
        href="#main"
        className="sr-only rounded-sm bg-you px-3 py-2 text-you-ink focus:not-sr-only focus:absolute focus:top-2 focus:left-2"
      >
        {t("skipToContent")}
      </a>
      <nav className="mx-auto flex h-14 max-w-[1320px] items-center gap-4 px-4 sm:px-6">
        <Link href="/projects" className="text-fg">
          <Logo />
        </Link>
        <Link href="/projects" className={`ml-2 text-sm font-medium text-fg-2 hover:text-fg ${ui.link}`}>
          {t("projects")}
        </Link>
        <Link href="/settings/account" className={`text-sm font-medium text-fg-2 hover:text-fg ${ui.link}`}>
          {t("settings")}
        </Link>
        <div className="ml-auto flex items-center gap-3">
          <ThemeToggle />
          {/* usePathname() is runtime data on dynamic routes such as /projects/[id]. */}
          <Suspense fallback={<span className="w-24" aria-hidden />}>
            <LocaleSwitcher />
          </Suspense>
          <SignOutButton />
        </div>
      </nav>
    </header>
  );
}
