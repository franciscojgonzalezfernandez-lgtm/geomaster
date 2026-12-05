"use client";

import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";

import { ui } from "@/components/ui/styles";
import type { PackView } from "@/lib/prompt-pack";

import { AutoRefresh } from "./scan-controls";

type Props = {
  view: PackView;
  start: () => Promise<{ error?: "generic" }>;
};

/**
 * "Suggest prompts" as one background pack (onboarding-agent REQ-24..REQ-27): core suggests a set, stores
 * it and starts a scan. The state lives in core, so this block shows the same progress after the user
 * leaves and comes back; it re-renders the page every few seconds while the pack runs.
 */
export function PromptPack({ view, start }: Props) {
  const t = useTranslations("Project.suggestions");
  const tRefusal = useTranslations("Project.refusals");
  const [pending, startTransition] = useTransition();
  const [failed, setFailed] = useState(false);
  const running = view.state === "running";

  function run() {
    setFailed(false);
    startTransition(async () => {
      const r = await start();
      if (r.error) setFailed(true);
    });
  }

  return (
    <div className={`flex flex-col gap-4 ${ui.card}`} aria-labelledby="suggestions-heading">
      <AutoRefresh active={running} />
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex max-w-prose flex-col gap-1">
          <h3 id="suggestions-heading" className="font-medium">
            {t("title")}
          </h3>
          <p className={ui.muted}>{t("intro")}</p>
        </div>
        <button type="button" onClick={run} disabled={pending || running} className={ui.buttonPrimary}>
          {pending || running ? t("running") : t("suggest")}
        </button>
      </div>

      {running && (
        <p role="status" className={ui.muted}>
          {t("progress")}
        </p>
      )}
      {failed && (
        <p role="alert" className={ui.error}>
          {t("errors.generic")}
        </p>
      )}
      {view.state === "finished" && (
        <div
          role={view.ok ? "status" : "alert"}
          className={`flex flex-col gap-1 rounded-sm border p-3 text-sm ${view.ok ? "border-line-2 text-fg" : "border-bad text-bad"}`}
        >
          {view.created > 0 && <p>{t("added", { created: view.created })}</p>}
          {view.scanStarted && <p>{t("analysisStarted")}</p>}
          {view.problem && (
            <p>{view.problem.ns === "refusals" ? tRefusal(view.problem.key as never) : t(`errors.${view.problem.key}` as never)}</p>
          )}
        </div>
      )}
    </div>
  );
}
