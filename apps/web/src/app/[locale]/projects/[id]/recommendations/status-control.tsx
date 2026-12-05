"use client";

import { useTranslations } from "next-intl";
import { useActionState, useId } from "react";

import { ui } from "@/components/ui/styles";
import type { RecStatus } from "@/lib/recommendations";

import type { RecStatusState } from "../actions";

/** Status select for one recommendation (REQ-21, REQ-22): only the allowed moves; status is text, not colour (REQ-23). */
export function StatusControl({
  action,
  status,
  targets,
}: {
  action: (prev: RecStatusState, form: FormData) => Promise<RecStatusState>;
  status: RecStatus;
  targets: RecStatus[];
}) {
  const t = useTranslations("Recommendations");
  const id = useId();
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-wrap items-end gap-2">
      <div className="flex flex-col gap-1">
        <label htmlFor={id} className="text-xs text-fg-3">
          {t("statusLabel")}
        </label>
        <select id={id} name="status" defaultValue="" className={`${ui.input} py-1 text-sm`} disabled={targets.length === 0}>
          <option value="" disabled>
            {t(`status.${status}`)}
          </option>
          {targets.map((s) => (
            <option key={s} value={s}>
              {t(`status.${s}`)}
            </option>
          ))}
        </select>
      </div>
      <button type="submit" disabled={pending || targets.length === 0} className={`${ui.buttonSecondary} py-1`}>
        {t("save")}
      </button>
      <p aria-live="polite" className="basis-full text-xs">
        {state.error ? <span className={ui.error}>{t(state.error)}</span> : state.saved ? <span className="text-fg-3">{t("saved")}</span> : null}
      </p>
    </form>
  );
}
