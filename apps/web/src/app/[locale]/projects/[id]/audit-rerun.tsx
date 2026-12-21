"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";

import type { RerunAuditState } from "./actions";

/** "Check again" for the web audit (web-audit REQ-6); a refusal is shown as an alert. */
export function AuditRerunButton({
  action,
  busy,
}: {
  action: (prev: RerunAuditState) => Promise<RerunAuditState>;
  busy: boolean;
}) {
  const t = useTranslations("Audit");
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col items-start gap-2">
      <button type="submit" disabled={pending || busy} className={ui.buttonSecondary}>
        {pending || busy ? t("running") : t("rerun")}
      </button>
      {state.error && (
        <p role="alert" className={ui.error}>
          {t(`refusals.${state.error}`)}
        </p>
      )}
    </form>
  );
}
