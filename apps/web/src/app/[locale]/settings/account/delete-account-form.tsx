"use client";

import { useTranslations } from "next-intl";
import { useActionState, useState } from "react";

import { ui } from "@/components/ui/styles";
import { confirmsDeletion, type DeleteAccountState } from "@/lib/account-settings";

type Action = (prev: DeleteAccountState, form: FormData) => Promise<DeleteAccountState>;

/** The button stays off until the user has typed their own address; the server checks it again. */
export function DeleteAccountForm({ action, email }: { action: Action; email: string }) {
  const t = useTranslations("AccountSettings");
  const [state, formAction, pending] = useActionState(action, {});
  const [typed, setTyped] = useState("");
  return (
    <form action={formAction} className="flex w-full flex-col items-start gap-3">
      <label htmlFor="confirm-email" className="text-sm font-medium">
        {t("confirmLabel")}
      </label>
      <input
        id="confirm-email"
        name="email"
        type="email"
        required
        autoComplete="off"
        value={typed}
        onChange={(e) => setTyped(e.target.value)}
        aria-invalid={state.error === "email" ? true : undefined}
        aria-describedby={state.error ? "delete-error" : undefined}
        className={`${ui.input} w-full max-w-sm`}
      />
      {state.error && (
        <p id="delete-error" role="alert" className={ui.error}>
          {t(`errors.${state.error}`)}
        </p>
      )}
      <button
        type="submit"
        disabled={pending || !confirmsDeletion(typed, email)}
        className="inline-flex items-center justify-center rounded-sm border border-bad px-4 py-2 text-sm font-semibold text-bad disabled:cursor-not-allowed disabled:opacity-60"
      >
        {pending ? t("deleting") : t("deleteButton")}
      </button>
    </form>
  );
}
