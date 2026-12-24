"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";

import { saveEmailChoice } from "./actions";

export function EmailChoiceForm({ scanEmails }: { scanEmails: boolean }) {
  const t = useTranslations("AccountSettings");
  const [state, action, pending] = useActionState(saveEmailChoice, null);
  return (
    <form action={action} className="flex flex-col items-start gap-4">
      <label className="flex items-start gap-3 text-sm">
        <input
          type="checkbox"
          name="scanEmails"
          // React resets the form to its defaults after the action, so the choice just made is the new default.
          defaultChecked={state?.scanEmails ?? scanEmails}
          className="mt-0.5 size-4 accent-(--gm-you)"
        />
        {t("emailsScan")}
      </label>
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
