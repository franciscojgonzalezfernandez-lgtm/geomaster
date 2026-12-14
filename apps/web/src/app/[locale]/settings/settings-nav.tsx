import { getTranslations } from "next-intl/server";

import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";

/** Title and tabs shared by the settings pages. */
export async function SettingsNav({ current }: { current: "account" | "billing" }) {
  const t = await getTranslations("Nav");
  const items = [
    { key: "account", icon: "user", href: "/settings/account" },
    { key: "billing", icon: "card", href: "/settings/billing" },
  ] as const;
  return (
    <nav aria-label={t("settings")} className="flex gap-6 border-b border-line">
      {items.map((i) => (
        <Link
          key={i.key}
          href={i.href}
          aria-current={i.key === current ? "page" : undefined}
          className={`-mb-px inline-flex items-center gap-2 border-b-2 pb-2 text-sm font-medium ${i.key === current ? "border-you text-fg" : `border-transparent text-fg-2 hover:text-fg ${ui.link}`}`}
        >
          <Icon name={i.icon} className="size-4.5" />
          {t(i.key)}
        </Link>
      ))}
    </nav>
  );
}
