import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { AccountLink } from "@/components/account-link";
import { HideOnScroll } from "@/components/hide-on-scroll";
import { LocaleSwitcher } from "@/components/locale-switcher";
import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { ThemeToggle } from "@/components/ui/theme-toggle";
import { Link } from "@/i18n/navigation";
import { routing, type AppLocale } from "@/i18n/routing";
import { freeToolPublished } from "@/lib/free-tool/engines";

/** Header of the public pages (landing, blog). `localePaths`: per-locale URLs of this page when its slug is translated. */
export async function SiteHeader({ localePaths }: { localePaths?: Partial<Record<AppLocale, string>> } = {}) {
  const [t, tNav] = await Promise.all([getTranslations("Home"), getTranslations("Nav")]);
  // A locale without this translation lands on its blog index instead of a 404.
  const paths = localePaths && (Object.fromEntries(routing.locales.map((l) => [l, localePaths[l] ?? `/${l}/blog`])) as Record<AppLocale, string>);
  return (
    <HideOnScroll>
      <div className="mx-auto flex h-16 max-w-6xl items-center gap-1.5 px-3 sm:gap-3 sm:px-6">
        <Link href="/" aria-label="GEOMASTER">
          <Logo />
        </Link>
        <nav className="ml-4 hidden gap-5 text-sm font-semibold text-fg-2 md:flex" aria-label={tNav("main")}>
          {freeToolPublished() && (
            <Link href="/check/chatgpt" className={`hover:text-fg ${ui.link}`}>
              {tNav("check")}
            </Link>
          )}
          <Link href="/pricing" className={`hover:text-fg ${ui.link}`}>
            {tNav("pricing")}
          </Link>
          <Link href="/blog" className={`hover:text-fg ${ui.link}`}>
            {tNav("blog")}
          </Link>
        </nav>
        <div className="ml-auto flex items-center gap-1 sm:gap-3">
          <ThemeToggle />
          <Suspense fallback={<span className="w-24" aria-hidden />}>
            <LocaleSwitcher paths={paths} />
          </Suspense>
          {/* The hero repeats sign-in below the field, so narrow screens keep the bar to one row. */}
          <span className="hidden sm:block">
            {/* Request-time (cookie): outside the prerendered shell; the fallback keeps the width (no layout shift). */}
            <Suspense fallback={<span className={`${ui.buttonSecondary} invisible`} aria-hidden>{t("cta")}</span>}>
              <AccountLink className={ui.buttonSecondary} />
            </Suspense>
          </span>
        </div>
      </div>
    </HideOnScroll>
  );
}
