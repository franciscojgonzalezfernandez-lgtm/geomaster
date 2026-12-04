"use client";

import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";

import { ui } from "@/components/ui/styles";
import {
  groupDrafts,
  MAX_PROMPT_TEXT,
  selectedPayload,
  toDrafts,
  type AcceptState,
  type Draft,
  type Profile,
  type Suggestion,
  type SuggestState,
} from "@/lib/prompt-suggestions";

type Props = {
  suggest: () => Promise<SuggestState>;
  accept: (prompts: Suggestion[]) => Promise<AcceptState>;
  languages: { code: string; name: string }[];
};

/**
 * AI-suggested prompt set (onboarding-agent REQ-15..REQ-17): ask core for suggestions, review them as an
 * editable checklist grouped by language and topic, and accept the ticked ones in one batch. The
 * hand-written prompt form stays next to it.
 */
export function PromptSuggestions({ suggest, accept, languages }: Props) {
  const t = useTranslations("Project.suggestions");
  const tTopic = useTranslations("Project.topics");
  const [drafts, setDrafts] = useState<Draft[]>([]);
  const [meta, setMeta] = useState<{ profile?: Profile | null; siteRead?: boolean }>({});
  const [message, setMessage] = useState<{ kind: "error" | "done"; text: string } | null>(null);
  const [suggesting, startSuggest] = useTransition();
  const [accepting, startAccept] = useTransition();

  const selected = drafts.filter((d) => d.selected).length;
  const names = new Map(languages.map((l) => [l.code, l.name]));

  function runSuggest() {
    setMessage(null);
    startSuggest(async () => {
      const r = await suggest();
      if (r.error) {
        setMessage({ kind: "error", text: t(`errors.${r.error}`, { allowed: r.allowed ?? 0 }) });
        return;
      }
      setDrafts(toDrafts(r.suggestions ?? []));
      setMeta({ profile: r.profile, siteRead: r.siteRead });
      if (!r.suggestions?.length) setMessage({ kind: "error", text: t("errors.unavailable") });
    });
  }

  function runAccept() {
    const payload = selectedPayload(drafts);
    if (payload.length === 0) return;
    setMessage(null);
    startAccept(async () => {
      const r = await accept(payload);
      if (r.error) {
        setMessage({ kind: "error", text: t(`acceptErrors.${r.error}`, { allowed: r.allowed ?? 0 }) });
        return;
      }
      setDrafts([]);
      setMeta({});
      setMessage({ kind: "done", text: t("accepted", { created: r.created ?? 0, skipped: r.skipped ?? 0 }) });
    });
  }

  const update = (key: string, patch: Partial<Draft>) =>
    setDrafts((all) => all.map((d) => (d.key === key ? { ...d, ...patch } : d)));
  const selectAll = (value: boolean) => setDrafts((all) => all.map((d) => ({ ...d, selected: value })));

  return (
    <div className={`flex flex-col gap-4 ${ui.card}`} aria-labelledby="suggestions-heading">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex max-w-prose flex-col gap-1">
          <h3 id="suggestions-heading" className="font-medium">
            {t("title")}
          </h3>
          <p className={ui.muted}>{t("intro")}</p>
        </div>
        <button type="button" onClick={runSuggest} disabled={suggesting || accepting} className={ui.buttonPrimary}>
          {suggesting ? t("suggesting") : drafts.length > 0 ? t("again") : t("suggest")}
        </button>
      </div>

      {suggesting && (
        <p role="status" className={ui.muted}>
          {t("progress")}
        </p>
      )}
      {message && (
        <p
          role={message.kind === "error" ? "alert" : "status"}
          className={
            message.kind === "error"
              ? "rounded-sm border border-bad p-3 text-sm text-bad"
              : "rounded-sm border border-line-2 p-3 text-sm text-fg"
          }
        >
          {message.text}
        </p>
      )}

      {drafts.length > 0 && (
        <div className="flex flex-col gap-4">
          {meta.profile && (meta.profile.brand || meta.profile.category) && (
            <p className="text-sm text-fg-2">
              {t("basedOn", {
                brand: meta.profile.brand,
                category: meta.profile.category,
                location: meta.profile.location || "—",
              })}
            </p>
          )}
          {meta.siteRead === false && <p className={ui.muted}>{t("siteNotRead")}</p>}

          <div className="flex flex-wrap items-center gap-3 text-sm">
            <span aria-live="polite">{t("selectedCount", { selected, total: drafts.length })}</span>
            <button type="button" onClick={() => selectAll(true)} className={`text-fg-2 underline ${ui.link}`}>
              {t("selectAll")}
            </button>
            <button type="button" onClick={() => selectAll(false)} className={`text-fg-2 underline ${ui.link}`}>
              {t("selectNone")}
            </button>
          </div>

          {groupDrafts(drafts, languages.map((l) => l.code)).map((group) => (
            <fieldset key={group.locale} className="flex flex-col gap-3">
              <legend className="mb-2 font-semibold">{names.get(group.locale) ?? group.locale}</legend>
              {group.topics.map(({ topic, drafts: items }) => (
                <div key={topic} className="flex flex-col gap-2">
                  <h4 className="text-sm font-semibold tracking-wide text-fg-2 uppercase">{tTopic(topic)}</h4>
                  <ul className="grid gap-2">
                    {items.map((d) => (
                      <li key={d.key} className="flex items-start gap-3">
                        <input
                          type="checkbox"
                          id={`s-${d.key}`}
                          checked={d.selected}
                          onChange={(e) => update(d.key, { selected: e.target.checked })}
                          aria-label={t("includeLabel", { text: d.text })}
                          className="mt-3 size-4 accent-you"
                        />
                        <textarea
                          value={d.text}
                          rows={1}
                          maxLength={MAX_PROMPT_TEXT}
                          onChange={(e) => update(d.key, { text: e.target.value })}
                          aria-label={t("editLabel")}
                          className={`${ui.input} min-h-10 w-full resize-y text-sm ${d.selected ? "" : "opacity-60"}`}
                        />
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </fieldset>
          ))}

          <div className="flex flex-wrap gap-3">
            <button
              type="button"
              onClick={runAccept}
              disabled={accepting || selected === 0}
              className={ui.buttonPrimary}
            >
              {accepting ? t("accepting") : t("accept", { count: selected })}
            </button>
            <button
              type="button"
              onClick={() => {
                setDrafts([]);
                setMeta({});
              }}
              disabled={accepting}
              className={ui.buttonSecondary}
            >
              {t("discard")}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
