"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";
import type { KeyPromptState } from "@/lib/scan-errors";

/** Marks a prompt as key, so it is measured twice a week (scan-engine REQ-24, REQ-25). */
export function KeyToggle({ action, isKey, text }: { action: (prev: KeyPromptState) => Promise<KeyPromptState>; isKey: boolean; text: string }) {
  const t = useTranslations("Project");
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="contents">
      <button
        type="submit"
        disabled={pending}
        aria-pressed={isKey}
        aria-label={t("keyToggle", { text })}
        title={t(isKey ? "keyRemove" : "keyAdd")}
        className={`grid size-8 place-items-center rounded-sm hover:bg-you/10 hover:text-you ${isKey ? "text-you" : "text-fg-3"}`}
      >
        <svg aria-hidden="true" viewBox="0 0 24 24" fill={isKey ? "currentColor" : "none"} stroke="currentColor" strokeWidth="1.6" strokeLinejoin="round" className="size-4">
          <path d="m12 3.8 2.5 5.2 5.7.8-4.1 4 1 5.7-5.1-2.7-5.1 2.7 1-5.7-4.1-4 5.7-.8Z" />
        </svg>
      </button>
      {state.error && (
        <p role="alert" className={`${ui.error} order-last basis-full`}>
          {t(`keyErrors.${state.error}`, { allowed: state.allowed ?? 0 })}
        </p>
      )}
    </form>
  );
}
