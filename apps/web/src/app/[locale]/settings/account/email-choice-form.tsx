"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";
import type { EmailChoices } from "@/lib/notifications";

import { saveEmailChoice } from "./actions";

export function EmailChoiceForm({ choices }: { choices: EmailChoices }) {
  const t = useTranslations("AccountSettings");
  const [state, action, pending] = useActionState(saveEmailChoice, null);
  return (
    <form action={action} className="flex flex-col items-start gap-4">
      {(
        [
          ["scanEmails", "emailsScan"],
          ["weeklySummary", "emailsWeekly"],
        ] as const
      ).map(([name, label]) => (
        <label key={name} className="flex items-start gap-3 text-sm">
          <input
            type="checkbox"
            name={name}
            // React resets the form to its defaults after the action, so the choice just made is the new default.
            defaultChecked={(state?.choices ?? choices)[name]}
            className="mt-0.5 size-4 accent-(--gm-you)"
          />
          {t(label)}
        </label>
      ))}
      <button type="submit" disabled={pending} className={ui.buttonSecondary}>
        {t("emailsSave")}
      </button>
      <p role="status" className="text-sm text-fg-2 empty:hidden">
        {!pending && state?.status === "saved" ? t("emailsSaved") : null}
      </p>
      {!pending && state?.status === "error" && (
        <p role="alert" className={ui.error}>
          {t("emailsError")}
        </p>
      )}
    </form>
  );
}
