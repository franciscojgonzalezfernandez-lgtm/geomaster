import { getTranslations } from "next-intl/server";

import { WhiskerScale } from "@/components/ui/data";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, type AnswerFilters } from "@/lib/answers";
import type { coreFor } from "@/lib/core";

import { EstimateRow } from "../estimate-row";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Engine = "openai" | "gemini" | "claude";
type Lang = "en" | "de" | "fr" | "es";
type Topic = "reviews" | "pricing" | "use_cases" | "alternatives" | "how_to" | "comparison";

/**
 * Prompts view results (dashboard T7, REQ-16, FR-DSH-02): presence and mention sentiment per topic,
 * then every prompt with each engine's hits and the brand it names first. Every figure links to the
 * answers behind it (REQ-17).
 */
export async function PromptResults({ core, projectId, base, scope }: { core: Core; projectId: string; base: string; scope: AnswerFilters }) {
  const [t, tTopic, tEngine, tLang, view] = await Promise.all([
    getTranslations("PromptsView"),
    getTranslations("Project.topics"),
    getTranslations("Engines"),
    getTranslations("Languages"),
    core.GET("/v1/projects/{projectId}/score/prompts", { params: { path: { projectId }, query: scope } }),
  ]);
  const v = view.data;
  if (!v) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  if (v.state !== "ready") {
    return <p className={`${ui.card} ${ui.muted}`}>{t(v.state === "scanning" ? "scanning" : "noData")}</p>;
  }
  const min = v.minAnswers ?? undefined;

  return (
    <>
      <section aria-labelledby="topics-heading" className={`${ui.card} flex flex-col gap-4`}>
        <h2 id="topics-heading" className={ui.h2}>
          {t("topicsTitle")}
        </h2>
        <div className="flex flex-col gap-3">
          {(v.topics ?? []).map((x) => (
            <EstimateRow
              key={x.topic}
              label={tTopic(x.topic as Topic)}
              sub={t("sentiment", { positive: x.sentiment?.positive ?? 0, neutral: x.sentiment?.neutral ?? 0, negative: x.sentiment?.negative ?? 0 })}
              estimate={x.presence}
              min={min}
            />
          ))}
          <WhiskerScale />
        </div>
      </section>

      <section aria-labelledby="results-heading" className="flex flex-col gap-3">
        <h2 id="results-heading" className={ui.h2}>
          {t("promptsTitle")}
        </h2>
        <ul className="grid gap-3">
          {(v.prompts ?? []).map((p) => (
            <li key={p.promptId} className={`${ui.card} flex flex-col gap-2`}>
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <p className="font-semibold">{p.text}</p>
                <span className={ui.muted}>
                  {tLang((p.locale ?? "en") as Lang)} · {tTopic((p.topic ?? "reviews") as Topic)}
                </span>
              </div>
              <ul className="grid gap-1 text-sm">
                {(p.engines ?? []).map((e) => (
                  <li key={e.engine} className="flex flex-wrap items-baseline justify-between gap-2">
                    <Link
                      href={answersHref(base, { ...scope, promptId: p.promptId, engine: e.engine })}
                      className={`text-fg ${ui.link}`}
                    >
                      {tEngine((e.engine ?? "openai") as Engine)}: {t("hits", { hits: e.hits ?? 0, answers: e.answers ?? 0 })}
                    </Link>
                    <span className="text-fg-2">
                      {e.topBrand
                        ? t(e.topBrand.kind === "own" ? "firstYou" : "first", { brand: e.topBrand.name ?? "" })
                        : t("noBrand")}
                    </span>
                  </li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
