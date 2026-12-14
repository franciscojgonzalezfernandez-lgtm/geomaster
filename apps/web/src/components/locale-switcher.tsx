"use client";

import { useRouter as useNextRouter } from "next/navigation";
import { useLocale, useTranslations } from "next-intl";
import { useTransition } from "react";

import { Select } from "@/components/ui/select";
import { usePathname, useRouter } from "@/i18n/navigation";
import { routing, type AppLocale } from "@/i18n/routing";
import { setInterfaceLocale } from "@/lib/locale-action";

/** Each language is named in itself (Deutsch, Français, …), so no per-locale strings are needed. */
const endonym = (l: AppLocale) => {
  const name = new Intl.DisplayNames([l], { type: "language" }).of(l) ?? l;
  return name.charAt(0).toLocaleUpperCase(l) + name.slice(1);
};

/** `paths`: full target path per locale, for pages whose slug is translated (blog posts). Without it the current path is kept. */
export function LocaleSwitcher({ paths }: { paths?: Record<AppLocale, string> } = {}) {
  const t = useTranslations("Nav");
  const locale = useLocale();
  const router = useRouter();
  const nextRouter = useNextRouter();
  const pathname = usePathname();
  const [pending, startTransition] = useTransition();

  function onChange(next: AppLocale) {
    startTransition(async () => {
      await setInterfaceLocale(next);
      if (paths) nextRouter.replace(paths[next]);
      else router.replace(pathname, { locale: next });
    });
  }

  return (
    <Select
      hideLabel
      size="sm"
      align="end"
      label={t("language")}
      value={locale}
      disabled={pending}
      options={routing.locales.map((l) => ({ value: l, label: endonym(l), lang: l }))}
      onChange={(v) => onChange(v as AppLocale)}
    />
  );
}
