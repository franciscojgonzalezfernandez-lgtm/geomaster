"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import type { EmailKind } from "@/lib/notification-email";

import { unsubscribe } from "./actions";

export function UnsubscribeForm({ token, kind }: { token: string; kind: EmailKind }) {
  const t = useTranslations("Unsubscribe");
  const [state, action, pending] = useActionState(unsubscribe.bind(null, token, kind), null);
  const settings = (
    <Link href="/settings/account" className={ui.buttonSecondary}>
      {t("settings")}
    </Link>
  );
  if (state === "done") {
    return (
      <div role="status" className="flex flex-col items-start gap-4">
        <h1 className={ui.h1}>{t(`${kind}.doneTitle`)}</h1>
        <p className="text-fg-2">{t("doneBody")}</p>
        {settings}
      </div>
    );
  }
  return (
    <form action={action} className="flex flex-col items-start gap-4">
      <h1 className={ui.h1}>{t(`${kind}.title`)}</h1>
      <p className="text-fg-2">{t(`${kind}.body`)}</p>
      {state && !pending && (
        <p role="alert" className={ui.error}>
          {t(state)}
        </p>
      )}
      {state === "invalid" ? (
        settings
      ) : (
        <button type="submit" disabled={pending} className={ui.buttonPrimary}>
          {t("button")}
        </button>
      )}
    </form>
  );
}
