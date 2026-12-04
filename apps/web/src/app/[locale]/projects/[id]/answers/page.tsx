import type { components } from "@geomaster/api-contract";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { SearchSuggestions } from "@/components/ui/search-suggestions";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, highlight, parseAnswerFilters, type Kind } from "@/lib/answers";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { BackLink, ProjectFrame } from "../project-frame";

type Answer = components["schemas"]["AnswerView"];
type Engine = "openai" | "gemini" | "claude";
type Lang = "en" | "de" | "fr" | "es";
type Topic = NonNullable<Answer["topic"]>;

const MARK: Record<Kind, string> = {
  own: "bg-you/20 text-fg underline decoration-you decoration-2 underline-offset-2",
  competitor: "bg-rival-1/20 text-fg underline decoration-rival-1 decoration-dashed decoration-2 underline-offset-2",
  untracked: "bg-panel-2 text-fg underline decoration-dotted underline-offset-2",
};

export default function AnswersPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]/answers">) {
  return (
    <Suspense fallback={<Loading />}>
      <Answers params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Answers");
  return <p role="status">{t("loading")}</p>;
}

/**
 * Answer list (dashboard T5, REQ-17..REQ-19): the literal answers behind a figure, filtered by the
 * drill-down link, newest scan first, one page at a time. Answer text is plain text with mention
 * spans; Gemini search suggestions render only in their sandboxed iframe.
 */
async function Answers({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/answers`);
  const [t, tProject, tEngine, tLang, tTopic] = await Promise.all([
    getTranslations("Answers"),
    getTranslations("Project"),
    getTranslations("Engines"),
    getTranslations("Languages"),
    getTranslations("Project.topics"),
  ]);
  const filters = parseAnswerFilters(query);
  const core = await coreFor(session);
  const [project, scans, page] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", { params: { path: { projectId: id } } }),
    core.GET("/v1/projects/{projectId}/answers", { params: { path: { projectId: id }, query: filters } }),
  ]);

  if (project.response.status === 404) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className={ui.h1}>{tProject("notFound")}</h1>
        <BackLink label={tProject("back")} />
      </div>
    );
  }
  if (!project.data || !scans.data) {
    return (
      <p role="alert" className={ui.error}>
        {tProject("loadError")}
      </p>
    );
  }

  const base = `/projects/${id}`;
  const { cursor, ...scope } = filters;
  const chips = [
    scope.engine && tEngine(scope.engine),
    scope.locale && tLang(scope.locale),
    scope.topic && tTopic(scope.topic),
    scope.mentioned === true && t("filterMentioned"),
    scope.mentioned === false && t("filterNotMentioned"),
    scope.brandId && t("filterBrand"),
    scope.promptId && t("filterPrompt"),
  ].filter((c): c is string => !!c);
  const items = page.data?.items ?? [];
  const next = page.data?.nextCursor;

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="answers">
      <section aria-labelledby="answers-heading" className="flex flex-col gap-4">
        <h2 id="answers-heading" className={ui.h2}>
          {t("title")}
        </h2>
        {chips.length > 0 && (
          <div className="flex flex-wrap items-center gap-2 text-sm">
            <span className="text-fg-2">{t("filteredBy")}</span>
            {chips.map((c) => (
              <span key={c} className={ui.chip}>
                {c}
              </span>
            ))}
            <Link href={answersHref(base, {})} className={`text-fg-2 ${ui.link}`}>
              {t("clear")}
            </Link>
          </div>
        )}
        {!page.data ? (
          <p role="alert" className={ui.error}>
            {page.response.status === 422 ? t("badFilter") : tProject("loadError")}
          </p>
        ) : items.length === 0 ? (
          <p className={ui.muted}>{t("empty")}</p>
        ) : (
          <ol className="flex flex-col gap-4">
            {items.map((a) => (
              <AnswerCard key={a.unitId} answer={a} engine={tEngine((a.engine ?? "openai") as Engine)} lang={tLang((a.locale ?? "en") as Lang)} topic={a.topic ? tTopic(a.topic as Topic) : ""} />
            ))}
          </ol>
        )}
        <nav aria-label={t("pages")} className="flex flex-wrap gap-3">
          {cursor && (
            <Link href={answersHref(base, scope)} className={ui.buttonSecondary}>
              {t("firstPage")}
            </Link>
          )}
          {next && (
            <Link href={answersHref(base, { ...scope, cursor: next })} className={ui.buttonSecondary}>
              {t("loadMore")}
            </Link>
          )}
        </nav>
      </section>
    </ProjectFrame>
  );
}

async function AnswerCard({ answer: a, engine, lang, topic }: { answer: Answer; engine: string; lang: string; topic: string }) {
  const [t, format] = await Promise.all([getTranslations("Answers"), getFormatter()]);
  const segments = highlight(a.answerText ?? "", a.mentions ?? []);
  const kindLabel = (k: Kind) => t(`kind.${k}`);

  return (
    <li className={`${ui.card} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="font-semibold">{a.promptText}</p>
        <p className="font-data text-xs text-fg-3">
          {[engine, a.modelVersion ?? a.model, lang, topic, a.answeredAt && format.dateTime(new Date(a.answeredAt), { dateStyle: "medium" })]
            .filter(Boolean)
            .join(" · ")}
          {a.cacheHit && ` · ${t("cached")}`}
        </p>
      </div>
      <p className="text-sm leading-relaxed whitespace-pre-line text-fg">
        {segments.map((s, i) =>
          s.mark ? (
            <mark key={i} title={`${s.mark.label} (${kindLabel(s.mark.kind)})`} className={`rounded-xs px-0.5 ${MARK[s.mark.kind]}`}>
              {s.text}
              <span className="sr-only"> ({kindLabel(s.mark.kind)})</span>
            </mark>
          ) : (
            s.text
          ),
        )}
      </p>
      {a.extraction !== "done" && <p className={ui.muted}>{t(`extraction.${a.extraction ?? "pending"}`)}</p>}
      {a.searchSuggestionsHtml ? (
        <SearchSuggestions html={a.searchSuggestionsHtml} />
      ) : (
        a.searchSuggestionsMissing && <p className={ui.muted}>{t("suggestionsMissing")}</p>
      )}
      {(a.citations ?? []).length > 0 && (
        <div className="flex flex-col gap-1">
          <p className="text-xs font-semibold tracking-wide text-fg-2 uppercase">{t("citations")}</p>
          <ul className="flex flex-col gap-1 text-sm">
            {(a.citations ?? []).map((c) => (
              <li key={c.url} className="flex flex-wrap items-baseline gap-2">
                <a href={c.url} target="_blank" rel="noopener noreferrer nofollow" className={`break-all text-fg-2 ${ui.link}`}>
                  {c.title ?? c.domain ?? c.url}
                </a>
                {c.kind === "own" && <span className={ui.chip}>{t("kind.own")}</span>}
              </li>
            ))}
          </ul>
        </div>
      )}
    </li>
  );
}
