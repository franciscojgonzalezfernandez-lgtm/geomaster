import { getTranslations } from "next-intl/server";

import { Badge, STRIPE, Tag } from "@/components/ui/badge";
import { InsufficientData, WhiskerRow, WhiskerScale } from "@/components/ui/data";
import { SentimentBar } from "@/components/ui/sentiment";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, type AnswerFilters } from "@/lib/answers";
import type { coreFor } from "@/lib/core";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Engine = "openai" | "gemini" | "claude";
type Lang = "en" | "de" | "fr" | "es";
type Topic = "reviews" | "pricing" | "use_cases" | "alternatives" | "how_to" | "comparison";

/**
 * Prompts view results (dashboard T7, REQ-16, FR-DSH-02): presence and mention sentiment per topic,
 * then every prompt with each engine's hits and the brand it names first. Every figure links to the
 * answers behind it (REQ-17).
 */
export async function PromptResults({
  core,
  projectId,
  base,
  scope,
  keyPrompts,
}: {
  core: Core;
  projectId: string;
  base: string;
  scope: AnswerFilters;
  /** Prompts measured twice a week, whose figures rest on more answers (scan-engine REQ-27). */
  keyPrompts: string[];
}) {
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
          {(v.topics ?? []).map((x) => {
            const e = x.presence;
            const mood = { positive: x.sentiment?.positive ?? 0, neutral: x.sentiment?.neutral ?? 0, negative: x.sentiment?.negative ?? 0 };
            return (
              <div key={x.topic} className="flex flex-col gap-1">
                {e?.sufficient && e.value != null && e.low != null && e.high != null ? (
                  <WhiskerRow label={tTopic(x.topic as Topic)} value={e.value} low={e.low} high={e.high} kind="percent" />
                ) : (
                  <div className="grid grid-cols-1 items-center gap-x-3 gap-y-1 text-sm sm:grid-cols-[8.5rem_minmax(0,1fr)]">
                    <p className="font-semibold text-fg">{tTopic(x.topic as Topic)}</p>
                    <InsufficientData count={e?.n ?? 0} min={min} />
                  </div>
                )}
                <SentimentBar {...mood} text={t("sentiment", mood)} />
              </div>
            );
          })}
          <WhiskerScale />
        </div>
      </section>

      <section aria-labelledby="results-heading" className="flex flex-col gap-3">
        <h2 id="results-heading" className={ui.h2}>
          {t("promptsTitle")}
        </h2>
        <p className={ui.muted}>{t("legend")}</p>
        <ul className="grid gap-3">
          {(v.prompts ?? []).map((p) => {
            const engines = p.engines ?? [];
            const hits = engines.reduce((n, e) => n + (e.hits ?? 0), 0);
            return (
              <li key={p.promptId} className={`${ui.card} ${STRIPE[hits > 0 ? "you" : "neutral"]} flex flex-col gap-3`}>
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <p className="min-w-0 font-semibold">{p.text}</p>
                  <span className="flex shrink-0 items-center gap-2">
                    {p.promptId && keyPrompts.includes(p.promptId) && <Badge tone="you">{t("key")}</Badge>}
                    <Tag title={tLang((p.locale ?? "en") as Lang)}>{(p.locale ?? "en").toUpperCase()}</Tag>
                    <span className={`${ui.chip} whitespace-nowrap`}>{tTopic((p.topic ?? "reviews") as Topic)}</span>
                  </span>
                </div>
                <ul className="grid gap-2 sm:grid-cols-3">
                  {engines.map((e) => {
                    const answers = e.answers ?? 0;
                    const named = e.hits ?? 0;
                    const sentence = t("hits", { hits: named, answers });
                    const first = e.topBrand ? t(e.topBrand.kind === "own" ? "firstYou" : "first", { brand: e.topBrand.name ?? "" }) : t("noBrand");
                    return (
                      <li key={e.engine} className="flex min-w-0 flex-col gap-1.5 rounded-sm border border-line p-2 text-sm">
                        <Link
                          href={answersHref(base, { ...scope, promptId: p.promptId, engine: e.engine })}
                          title={sentence}
                          className="flex items-baseline justify-between gap-2 text-fg hover:underline"
                        >
                          <span className="font-semibold">{tEngine((e.engine ?? "openai") as Engine)}</span>
                          <span className="font-data text-xs">
                            <span aria-hidden="true">
                              <span className={named > 0 ? "font-semibold text-you" : "text-fg-3"}>{named}</span>
                              <span className="text-fg-3"> / {answers}</span>
                            </span>
                            <span className="sr-only">{sentence}</span>
                          </span>
                        </Link>
                        <span aria-hidden="true" className="flex h-1.5 gap-0.5">
                          {Array.from({ length: Math.min(answers, 12) }, (_, i) => (
                            <span key={i} className={`flex-1 rounded-full ${i < Math.round((named / Math.max(answers, 1)) * Math.min(answers, 12)) ? "bg-you" : "bg-line-2"}`} />
                          ))}
                        </span>
                        <span title={first} className="min-w-0">
                          {e.topBrand ? (
                            e.topBrand.kind === "own" ? (
                              <Badge tone="you" icon="check">
                                <span className="sr-only">{first}</span>
                                <span aria-hidden="true">1 · {e.topBrand.name}</span>
                              </Badge>
                            ) : (
                              <span className="flex min-w-0 items-center gap-1 font-data text-xs text-fg-2">
                                <span aria-hidden="true" className="text-rival-1">1 ·</span>
                                <span aria-hidden="true" className="truncate">{e.topBrand.name}</span>
                                <span className="sr-only">{first}</span>
                              </span>
                            )
                          ) : (
                            <span className="font-data text-xs text-fg-3">
                              <span aria-hidden="true">–</span>
                              <span className="sr-only">{first}</span>
                            </span>
                          )}
                        </span>
                      </li>
                    );
                  })}
                </ul>
              </li>
            );
          })}
        </ul>
      </section>
    </>
  );
}
