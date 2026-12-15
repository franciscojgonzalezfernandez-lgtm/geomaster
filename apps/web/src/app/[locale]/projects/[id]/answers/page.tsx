import type { components } from "@geomaster/api-contract";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge, STRIPE, Tag } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { Count } from "@/components/ui/meter";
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
            <span className="text-xs text-fg-3">{t("filteredBy")}</span>
            {chips.map((c) => (
              <Tag key={c}>{c}</Tag>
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

/** The link glyph of a cited source (not in the shared icon set). */
function SourceIcon({ className = "size-3.5" }: { className?: string }) {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" className={`shrink-0 ${className}`}>
      <path d="M10 14a4.5 4.5 0 0 0 6.4 0l3-3A4.5 4.5 0 0 0 13 4.600l-1.2 1.2M14 10a4.5 4.5 0 0 0-6.400 0l-3 3A4.5 4.5 0 0 0 11 19.400l1.200-1.200" />
    </svg>
  );
}

function hostOf(url: string | undefined): string {
  try {
    return new URL(url ?? "").hostname.replace(/^www\./, "");
  } catch {
    return url ?? "";
  }
}

/**
 * One answer, read at a glance (web-design REQ-23): the verdict (named or not) as stripe and badge,
 * rivals and sources as counts, engine, language, topic, date and model as tags, sources as chips.
 */
async function AnswerCard({ answer: a, engine, lang, topic }: { answer: Answer; engine: string; lang: string; topic: string }) {
  const [t, format] = await Promise.all([getTranslations("Answers"), getFormatter()]);
  const mentions = a.mentions ?? [];
  const citations = a.citations ?? [];
  const segments = highlight(a.answerText ?? "", mentions);
  const kindLabel = (k: Kind) => t(`kind.${k}`);
  const analysed = a.extraction === "done";
  const named = mentions.some((m) => m.kind === "own");
  const rivals = new Set(mentions.filter((m) => m.kind === "competitor").map((m) => m.brandId ?? m.name)).size;
  const model = a.modelVersion ?? a.model;

  return (
    <li className={`${ui.card} ${STRIPE[named ? "you" : "neutral"]} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
        {named ? (
          <Badge tone="you" icon="check">
            {t("filterMentioned")}
          </Badge>
        ) : (
          <Badge tone={analysed ? "neutral" : "warn"} icon={analysed ? "minus" : undefined}>
            {t(analysed ? "filterNotMentioned" : "notAnalysed")}
          </Badge>
        )}
        {rivals > 0 && (
          <Count icon={<Icon name="competitors" className="size-3.5 text-rival-1" />} value={rivals} text={t("rivalsNamed", { count: rivals })} />
        )}
        {citations.length > 0 && <Count icon={<SourceIcon />} value={citations.length} text={t("sourcesCited", { count: citations.length })} />}
        <div className="flex flex-wrap items-center gap-2 sm:ml-auto">
          <Tag>{engine}</Tag>
          <Tag title={lang}>{(a.locale ?? "en").toUpperCase()}</Tag>
          {topic && <span className={`${ui.chip} whitespace-nowrap`}>{topic}</span>}
          {a.answeredAt && (
            <time dateTime={a.answeredAt} className="inline-flex items-center gap-1 font-data text-xs whitespace-nowrap text-fg-2">
              <Icon name="calendar" className="size-3.5" />
              {format.dateTime(new Date(a.answeredAt), { dateStyle: "medium" })}
            </time>
          )}
          {model && (
            <span title={t("model")} className="rounded-sm border border-line px-1.5 py-px font-data text-xs break-all text-fg-3">
              <span className="sr-only">{t("model")}: </span>
              {model}
            </span>
          )}
          {a.cacheHit && <Badge>{t("cached")}</Badge>}
        </div>
      </div>
      <p className="font-semibold">{a.promptText}</p>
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
      {!analysed && <p className={ui.muted}>{t(a.extraction === "failed" ? "extraction.failed" : "extraction.pending")}</p>}
      {a.searchSuggestionsHtml ? (
        <SearchSuggestions html={a.searchSuggestionsHtml} />
      ) : (
        a.searchSuggestionsMissing && <p className={ui.muted}>{t("suggestionsMissing")}</p>
      )}
      {citations.length > 0 && (
        <div className="flex flex-col gap-1.5">
          <p className="flex items-center gap-1.5 text-xs font-semibold tracking-wide text-fg-2 uppercase">
            <SourceIcon />
            {t("citations")}
          </p>
          <ul className="flex flex-wrap gap-1.5">
            {citations.map((c) => {
              const host = c.domain ?? hostOf(c.url);
              const own = c.kind === "own";
              return (
                <li key={c.url} className="max-w-full">
                  <a
                    href={c.url}
                    target="_blank"
                    rel="noopener noreferrer nofollow"
                    title={c.title ? `${c.title}\n${c.url ?? ""}` : c.url}
                    className={`inline-flex max-w-full items-center gap-1.5 rounded-sm border px-2 py-0.5 font-data text-xs transition-colors duration-(--gm-dur-fast) hover:bg-panel-2 hover:text-fg ${own ? "border-you text-fg" : "border-line-2 text-fg-2"}`}
                  >
                    <span className="truncate">{host}</span>
                    {c.title && <span className="sr-only">: {c.title}</span>}
                    {own && <Badge tone="you">{t("kind.own")}</Badge>}
                  </a>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </li>
  );
}
