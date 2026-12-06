import { getLocale, getTranslations } from "next-intl/server";

import { Logo } from "@/components/ui/logo";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";

/** Footer of the public pages: crawlable links to every public section. */
export async function SiteFooter() {
  const [t, tNav, locale] = await Promise.all([getTranslations("Footer"), getTranslations("Nav"), getLocale()]);
  return (
    <footer className="border-t border-line">
      <div className="mx-auto flex max-w-6xl flex-col gap-4 px-4 py-8 text-sm text-fg-3 sm:flex-row sm:items-center sm:px-6">
        <div className="flex flex-col gap-1">
          <Logo />
          <p>{t("tagline")}</p>
        </div>
        <nav aria-label={t("label")} className="flex flex-wrap gap-x-5 gap-y-2 font-semibold text-fg-2 sm:ml-auto">
          <Link href="/pricing" className={ui.link}>
            {tNav("pricing")}
          </Link>
          <Link href="/blog" className={ui.link}>
            {tNav("blog")}
          </Link>
          <Link href="/glossary" className={ui.link}>
            {tNav("glossary")}
          </Link>
          <Link href="/compare" className={ui.link}>
            {tNav("compare")}
          </Link>
          {/* A route handler, not a page: plain anchor so the client router does not intercept it. */}
          <a href={`/${locale}/blog/rss.xml`} className={ui.link}>
            {t("rss")}
          </a>
          <Link href="/signin" className={ui.link}>
            {t("signIn")}
          </Link>
        </nav>
      </div>
    </footer>
  );
}
