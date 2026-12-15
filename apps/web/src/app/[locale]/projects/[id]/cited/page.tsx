import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge, STRIPE, Tag, type Tone } from "@/components/ui/badge";
import { ShareBars } from "@/components/ui/data";
import { Icon } from "@/components/ui/icons";
import { Count } from "@/components/ui/meter";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, type AnswerFilters } from "@/lib/answers";
import { CLASSES, citedRows, parseClass, type CitationClass } from "@/lib/cited";
import { coreFor } from "@/lib/core";
import { filterSearch, parseFilters, scoreQuery, type Filters } from "@/lib/filters";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { FilterBar } from "../filter-bar";
import { BackLink, ProjectFrame } from "../project-frame";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Engine = "openai" | "gemini" | "claude";
type Lang = "en" | "de" | "fr" | "es";

/** Whose page the AIs cite: yours, a rival's, or someone else's. */
const CLASS_TONE: Record<CitationClass, Tone> = { own: "you", competitor: "warn", third_party: "neutral" };

export default function CitedPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]/cited">) {
  return (
    <Suspense fallback={<Loading />}>
      <Cited params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Cited pages view (dashboard T9, REQ-16, FR-DSH-04): rail, filters, then the cited domains stream in. */
async function Cited({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/cited`);
  const [t, tLang, tEngine] = await Promise.all([getTranslations("Project"), getTranslations("Languages"), getTranslations("Engines")]);
  const core = await coreFor(session);
  const [project, scans] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", { params: { path: { projectId: id } } }),
  ]);
  if (project.response.status === 404) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className={ui.h1}>{t("notFound")}</h1>
        <BackLink label={t("back")} />
      </div>
    );
  }
  if (!project.data || !scans.data) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const languages = (project.data.languages ?? []) as Lang[];
  const filters = parseFilters(query, languages);
  const cls = parseClass(query.class);

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="cited">
      <FilterBar
        filters={filters}
        languages={languages.map((l) => ({ value: l, label: tLang(l) }))}
        engineNames={{ openai: tEngine("openai"), gemini: tEngine("gemini"), claude: tEngine("claude") }}
        showPeriod={false}
      />
      <Suspense key={`${JSON.stringify(filters)}${cls}`} fallback={<p role="status" className={`${ui.card} ${ui.muted}`}>{t("loading")}</p>}>
        <Domains core={core} projectId={id} filters={filters} cls={cls} />
      </Suspense>
    </ProjectFrame>
  );
}

async function Domains({ core, projectId, filters, cls }: { core: Core; projectId: string; filters: Filters; cls?: CitationClass }) {
  const scope: AnswerFilters = scoreQuery(filters);
  const [t, tEngine, view] = await Promise.all([
    getTranslations("CitedPages"),
    getTranslations("Engines"),
    core.GET("/v1/projects/{projectId}/citations", { params: { path: { projectId }, query: { ...scope, ...(cls && { class: cls }) } } }),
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
  const base = `/projects/${projectId}`;
  const search = filterSearch(filters);
  const classHref = (c?: CitationClass) => {
    const q = new URLSearchParams(search.slice(1));
    if (c) q.set("class", c);
    const s = q.toString();
    return `${base}/cited${s ? `?${s}` : ""}`;
  };
  const domains = v.domains ?? [];
  const rows = citedRows(domains, v.answers ?? 0);

  return (
    <section aria-labelledby="cited-heading" className={`${ui.card} flex flex-col gap-4`}>
      <div className="flex flex-col gap-1">
        <h2 id="cited-heading" className={ui.h2}>
          {t("title")}
        </h2>
        <p className="flex items-center gap-3" title={t("summary", { cited: v.answersWithCitations ?? 0, answers: v.answers ?? 0 })}>
          <span className="shrink-0 font-data leading-none" aria-hidden="true">
            <span className="text-xl font-semibold text-you">{v.answersWithCitations ?? 0}</span>
            <span className="text-xs text-fg-3"> / {v.answers ?? 0}</span>
          </span>
          <span aria-hidden="true" className="h-2 max-w-xs min-w-0 flex-1 overflow-hidden rounded-full border border-line-2">
            <span className="block h-full bg-you" style={{ width: `${(v.answers ?? 0) > 0 ? ((v.answersWithCitations ?? 0) / (v.answers ?? 1)) * 100 : 0}%` }} />
          </span>
          <span className="sr-only">{t("summary", { cited: v.answersWithCitations ?? 0, answers: v.answers ?? 0 })}</span>
        </p>
      </div>
      <nav aria-label={t("classLabel")} className="flex flex-wrap gap-2 text-sm">
        {[undefined, ...CLASSES].map((c) => (
          <Link
            key={c ?? "all"}
            href={classHref(c)}
            aria-current={c === cls ? "page" : undefined}
            className={`rounded-sm border px-3 py-1 ${c === cls ? "border-you bg-you font-semibold text-you-ink" : "border-line-2 text-fg-2 hover:bg-panel-2"}`}
          >
            {t(`class.${c ?? "all"}`)}
          </Link>
        ))}
      </nav>
      {domains.length === 0 ? (
        <p className={ui.muted}>{t("empty")}</p>
      ) : (
        <>
          <ShareBars rows={rows.slice(0, 10)} />
          <ul className="flex flex-col gap-2">
            {domains.map((d) => {
              const kind = parseClass(d.domainClass) ?? "third_party";
              return (
              <li key={d.domain} className={`${STRIPE[CLASS_TONE[kind]]} flex flex-col gap-1.5 rounded-sm border border-line py-2.5 pr-3 pl-3`}>
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
                  <span className="font-semibold break-all">{d.domain}</span>
                  <Badge tone={CLASS_TONE[kind]}>{t(`class.${kind}`)}</Badge>
                  <Count icon={<Icon name="answers" className="size-3.5" />} value={d.answers ?? 0} text={t("answers", { count: d.answers ?? 0 })} />
                  <span className="flex flex-wrap gap-1.5 sm:ml-auto">
                    {(d.engines ?? []).map((e) => (
                      <Tag key={e}>{tEngine(e as Engine)}</Tag>
                    ))}
                  </span>
                </div>
                <ul className="flex flex-col gap-0.5 text-sm">
                  {(d.urls ?? []).map((u) => (
                    <li key={u.url} className="flex items-baseline justify-between gap-3">
                      <a href={u.url} target="_blank" rel="noopener noreferrer nofollow" className={`min-w-0 truncate text-fg-2 ${ui.link}`}>
                        {u.url}
                      </a>
                      <span className="shrink-0 font-data text-xs text-fg-3">{u.answers}</span>
                    </li>
                  ))}
                </ul>
                {d.brandId && (
                  <Link href={answersHref(base, { ...scope, brandId: d.brandId })} className={`text-sm text-fg-2 ${ui.link}`}>
                    {t("brandAnswers")}
                  </Link>
                )}
              </li>
              );
            })}
          </ul>
        </>
      )}
    </section>
  );
}
