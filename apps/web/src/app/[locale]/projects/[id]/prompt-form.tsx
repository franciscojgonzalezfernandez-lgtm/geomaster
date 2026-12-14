"use client";

import { useTranslations } from "next-intl";
import { useActionState } from "react";

import { Select } from "@/components/ui/select";
import { ui } from "@/components/ui/styles";
import { TOPICS, type AddPromptState } from "@/lib/scan-errors";

type Props = {
  action: (prev: AddPromptState, form: FormData) => Promise<AddPromptState>;
  languages: { code: string; name: string }[];
  defaultLanguage: string;
};

const field = ui.input;

/** Add a prompt in one of the project's languages under one of the six topics (REQ-1). */
export function PromptForm({ action, languages, defaultLanguage }: Props) {
  const t = useTranslations("Project");
  const [state, formAction, pending] = useActionState(action, {});
  const message = state.error ? t(`promptErrors.${state.error}`, { allowed: state.allowed ?? 0 }) : null;

  return (
    <form
      action={formAction}
      className={`flex flex-col gap-3 ${ui.card}`}
      aria-describedby={message ? "prompt-error" : undefined}
    >
      {message && (
        <p id="prompt-error" role="alert" className="rounded-sm border border-bad p-3 text-sm text-bad">
          {message}
        </p>
      )}
      <div className="flex flex-col gap-1">
        <label htmlFor="prompt-text" className="font-medium">
          {t("promptText")}
        </label>
        <textarea
          id="prompt-text"
          name="text"
          required
          rows={2}
          maxLength={2000}
          defaultValue={state.values?.text}
          aria-invalid={state.error === "text" ? true : undefined}
          className={field}
        />
      </div>
      <div className="flex flex-wrap gap-4">
        <Select
          id="prompt-locale"
          name="locale"
          label={t("promptLanguage")}
          value={state.values?.locale ?? defaultLanguage}
          options={languages.map((l) => ({ value: l.code, label: l.name }))}
        />
        <Select
          id="prompt-topic"
          name="topic"
          label={t("promptTopic")}
          value={state.values?.topic ?? TOPICS[0]}
          options={TOPICS.map((topic) => ({ value: topic, label: t(`topics.${topic}`) }))}
        />
      </div>
      <div>
        <button
          type="submit"
          disabled={pending}
          className={ui.buttonSecondary}
        >
          {pending ? t("promptAdding") : t("promptAdd")}
        </button>
      </div>
    </form>
  );
}
