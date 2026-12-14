"use client";

import { useTranslations } from "next-intl";
import { useActionState, useId } from "react";

import { ui } from "@/components/ui/styles";
import type { BrandFormState } from "@/lib/brands";

type Action = (prev: BrandFormState, form: FormData) => Promise<BrandFormState>;

function ErrorNote({ id, state }: { id: string; state: BrandFormState }) {
  const t = useTranslations("Brands");
  if (!state.error) return null;
  return (
    <p id={id} role="alert" className="text-sm text-bad">
      {t(`errors.${state.error}`, { allowed: state.allowed ?? 0 })}
    </p>
  );
}

/** Rename the own brand or a competitor (extraction-analysis REQ-1). */
export function RenameForm({ action, name, label }: { action: Action; name: string; label: string }) {
  const t = useTranslations("Brands");
  const id = useId();
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col gap-1">
      <label htmlFor={`${id}-name`} className="text-sm font-medium">
        {label}
      </label>
      <div className="flex flex-wrap gap-2">
        <input
          id={`${id}-name`}
          name="name"
          required
          maxLength={120}
          defaultValue={name}
          aria-invalid={state.error ? true : undefined}
          aria-describedby={state.error ? `${id}-error` : undefined}
          className={ui.input}
        />
        <button type="submit" disabled={pending} className={ui.buttonSecondary}>
          {t("rename")}
        </button>
      </div>
      <ErrorNote id={`${id}-error`} state={state} />
    </form>
  );
}

/** Add a name or domain alias to a brand (REQ-1). */
export function AliasForm({ action, brand }: { action: Action; brand: string }) {
  const t = useTranslations("Brands");
  const id = useId();
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col gap-1">
      <div className="flex flex-wrap items-end gap-2">
        <div className="flex flex-col gap-1">
          <label htmlFor={`${id}-kind`} className="text-sm font-medium">
            {t("aliasKind")}
          </label>
          <select id={`${id}-kind`} name="kind" defaultValue="name" className={ui.input}>
            <option value="name">{t("kinds.name")}</option>
            <option value="domain">{t("kinds.domain")}</option>
          </select>
        </div>
        <div className="flex flex-col gap-1">
          <label htmlFor={`${id}-value`} className="text-sm font-medium">
            {t("aliasValue")}
          </label>
          <input
            id={`${id}-value`}
            name="value"
            required
            maxLength={253}
            aria-invalid={state.error ? true : undefined}
            aria-describedby={state.error ? `${id}-error` : undefined}
            className={ui.input}
          />
        </div>
        <button type="submit" disabled={pending} aria-label={t("aliasAddLabel", { brand })} className={ui.buttonSecondary}>
          {t("aliasAdd")}
        </button>
      </div>
      <ErrorNote id={`${id}-error`} state={state} />
    </form>
  );
}

/** Add a competitor with an optional domain and name aliases (REQ-2); disabled at the plan limit. */
export function CompetitorForm({ action, full }: { action: Action; full: boolean }) {
  const t = useTranslations("Brands");
  const id = useId();
  const [state, formAction, pending] = useActionState(action, {});
  const invalid = (f: "name" | "domain" | "alias") => (state.error === f ? true : undefined);
  return (
    <form action={formAction} className={`flex flex-col gap-3 ${ui.card}`} aria-describedby={state.error ? `${id}-error` : undefined}>
      <h3 className="font-semibold">{t("competitorAddTitle")}</h3>
      <ErrorNote id={`${id}-error`} state={state} />
      <div className="flex flex-wrap gap-4">
        <div className="flex flex-col gap-1">
          <label htmlFor={`${id}-name`} className="text-sm font-medium">
            {t("competitorName")}
          </label>
          <input id={`${id}-name`} name="name" required maxLength={120} aria-invalid={invalid("name")} className={ui.input} />
        </div>
        <div className="flex flex-col gap-1">
          <label htmlFor={`${id}-domain`} className="text-sm font-medium">
            {t("competitorDomain")}
          </label>
          <input
            id={`${id}-domain`}
            name="domain"
            maxLength={253}
            placeholder="example.ch"
            aria-invalid={invalid("domain")}
            className={ui.input}
          />
        </div>
        <div className="flex min-w-[14rem] flex-1 flex-col gap-1">
          <label htmlFor={`${id}-aliases`} className="text-sm font-medium">
            {t("competitorAliases")}
          </label>
          <input
            id={`${id}-aliases`}
            name="aliases"
            aria-describedby={`${id}-aliases-hint`}
            aria-invalid={invalid("alias")}
            className={ui.input}
          />
          <p id={`${id}-aliases-hint`} className="text-xs text-fg-3">
            {t("competitorAliasesHint")}
          </p>
        </div>
      </div>
      <div>
        <button type="submit" disabled={pending || full} className={ui.buttonSecondary}>
          {pending ? t("adding") : t("competitorAdd")}
        </button>
      </div>
    </form>
  );
}
