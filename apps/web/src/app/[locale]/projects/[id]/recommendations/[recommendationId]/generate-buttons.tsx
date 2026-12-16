"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import type { ArtifactType } from "@/lib/artifacts";

import type { ArtifactActionState } from "../../actions";

/** One button per artifact type the recommendation offers (artifacts REQ-21); core's refusals become messages. */
export function GenerateButtons({
  types,
  busy,
  noneLeft,
  action,
}: {
  types: ArtifactType[];
  busy: ArtifactType[];
  noneLeft: boolean;
  action: (prev: ArtifactActionState, form: FormData) => Promise<ArtifactActionState>;
}) {
  const t = useTranslations("Artifacts");
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col gap-2">
      <div className="flex flex-wrap gap-2">
        {types.map((type) => (
          <button
            key={type}
            type="submit"
            name="type"
            value={type}
            disabled={pending || noneLeft || busy.includes(type)}
            className={ui.buttonPrimary}
          >
            <Icon name="plus" className="size-4" />
            {t(`generate.${type}`)}
          </button>
        ))}
      </div>
      <p className="text-xs text-fg-3">{noneLeft ? t("noneLeft") : t("generateNote")}</p>
      <span aria-live="polite" className="text-sm">
        {pending ? <span className="text-fg-3">{t("starting")}</span> : state.error ? <span className={ui.error}>{t(`problem.${state.error}`)}</span> : null}
      </span>
    </form>
  );
}
