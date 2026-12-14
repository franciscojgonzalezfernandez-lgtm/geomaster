"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { ui } from "@/components/ui/styles";
import type { RecStatus } from "@/lib/recommendations";

import type { RecStatusState } from "../actions";

/**
 * One-click status moves for a recommendation (REQ-21, REQ-22): a button per allowed target, named
 * by the status it leads to (status is text, not colour: REQ-23).
 */
export function StatusControl({
  action,
  targets,
}: {
  action: (prev: RecStatusState, form: FormData) => Promise<RecStatusState>;
  targets: RecStatus[];
}) {
  const t = useTranslations("Recommendations");
  const [state, formAction, pending] = useActionState(action, {});
  if (targets.length === 0) return null;
  return (
    <form action={formAction} className="flex flex-wrap items-center gap-2">
      <span className="text-xs text-fg-3">{t("moveTo")}</span>
      <span role="group" aria-label={t("moveTo")} className="flex flex-wrap overflow-hidden rounded-full border border-line-2">
        {targets.map((s) => (
          <button
            key={s}
            type="submit"
            name="status"
            value={s}
            disabled={pending}
            className="border-l border-line-2 px-3 py-1 text-sm text-fg-2 transition-colors duration-(--gm-dur-fast) first:border-l-0 hover:bg-panel-2 hover:text-fg focus-visible:bg-panel-2 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-you disabled:cursor-not-allowed disabled:opacity-60"
          >
            {t(`status.${s}`)}
          </button>
        ))}
      </span>
      <span aria-live="polite" className="text-xs">
        {state.error ? <span className={ui.error}>{t(state.error)}</span> : state.saved ? <span className="text-fg-3">{t("saved")}</span> : null}
      </span>
    </form>
  );
}
