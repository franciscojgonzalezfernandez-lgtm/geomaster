"use client";

import { useTranslations } from "next-intl";
import { useActionState, useState } from "react";

import { ui } from "@/components/ui/styles";
import type { ArtifactType } from "@/lib/artifacts";

import type { ArtifactActionState } from "../../actions";

type FaqItem = { question: string; answer: string; sources: string[] };
type Action = (prev: ArtifactActionState, form: FormData) => Promise<ArtifactActionState>;

/**
 * Copy, Edit, Reset and Regenerate for one artifact (artifacts REQ-15). FAQs are edited per question;
 * a brief as JSON; a schema as its JSON-LD. The generated version is always kept by core.
 */
export function ArtifactTools({
  type,
  copy,
  edited,
  editValue,
  faq,
  ready,
  regenerate,
  edit,
  schemaSources,
}: {
  type: ArtifactType;
  copy: string;
  edited: boolean;
  editValue: string;
  faq: FaqItem[];
  ready: boolean;
  regenerate: (prev: ArtifactActionState) => Promise<ArtifactActionState>;
  edit: Action;
  schemaSources?: string[];
}) {
  const t = useTranslations("Artifacts");
  const [regenState, regenAction, regenPending] = useActionState(regenerate, {});
  const [editState, editAction, editPending] = useActionState(edit, {});
  const [editing, setEditing] = useState(false);
  const [copied, setCopied] = useState(false);
  const [text, setText] = useState(editValue);
  const [items, setItems] = useState(faq);

  const payload =
    type === "faq" ? JSON.stringify({ items }) : type === "schema" ? JSON.stringify({ jsonld: text, sources: schemaSources ?? [] }) : text;

  async function onCopy() {
    try {
      await navigator.clipboard.writeText(copy);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  const error = regenState.error ?? editState.error;
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-2">
        {ready && (
          <>
            <button type="button" onClick={onCopy} className={ui.buttonPrimary}>
              {t(type === "schema" ? "copyScript" : "copy")}
            </button>
            <button type="button" onClick={() => setEditing((e) => !e)} aria-expanded={editing} className={ui.buttonSecondary}>
              {t("edit")}
            </button>
            {edited && (
              <form action={editAction}>
                <input type="hidden" name="content" value="" />
                <button type="submit" disabled={editPending} className={ui.buttonSecondary}>
                  {t("reset")}
                </button>
              </form>
            )}
          </>
        )}
        <form action={regenAction}>
          <button type="submit" disabled={regenPending} className={ui.buttonSecondary}>
            {t(ready ? "regenerate" : "tryAgain")}
          </button>
        </form>
      </div>
      <p aria-live="polite" className="text-sm">
        {error ? (
          <span className={ui.error}>{t(`problem.${error}`)}</span>
        ) : copied ? (
          <span className="text-fg-3">{t("copied")}</span>
        ) : editState.saved ? (
          <span className="text-fg-3">{t("saved")}</span>
        ) : ready ? (
          <span className="text-fg-3">{t("regenerateNote")}</span>
        ) : null}
      </p>

      {editing && (
        <form action={editAction} className={`${ui.card} flex flex-col gap-3`}>
          <input type="hidden" name="content" value={payload} />
          {type === "faq" ? (
            items.map((item, i) => (
              <fieldset key={i} className="flex flex-col gap-1">
                <legend className="text-xs text-fg-3">{t("questionN", { number: i + 1 })}</legend>
                <label className="sr-only" htmlFor={`q-${i}`}>
                  {t("question")}
                </label>
                <input
                  id={`q-${i}`}
                  className={ui.input}
                  value={item.question}
                  onChange={(e) => setItems(items.map((x, j) => (j === i ? { ...x, question: e.target.value } : x)))}
                />
                <label className="sr-only" htmlFor={`a-${i}`}>
                  {t("answer")}
                </label>
                <textarea
                  id={`a-${i}`}
                  rows={3}
                  className={ui.input}
                  value={item.answer}
                  onChange={(e) => setItems(items.map((x, j) => (j === i ? { ...x, answer: e.target.value } : x)))}
                />
              </fieldset>
            ))
          ) : (
            <>
              <label htmlFor="artifact-json" className="text-sm text-fg-2">
                {t(type === "schema" ? "editSchema" : "editBrief")}
              </label>
              <textarea
                id="artifact-json"
                rows={18}
                spellCheck={false}
                className={`${ui.input} font-data text-xs`}
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
            </>
          )}
          <div className="flex gap-2">
            <button type="submit" disabled={editPending} className={ui.buttonPrimary}>
              {t("save")}
            </button>
            <button type="button" onClick={() => setEditing(false)} className={ui.buttonSecondary}>
              {t("cancel")}
            </button>
          </div>
        </form>
      )}
    </div>
  );
}
