import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ui } from "@/components/ui/styles";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { parseRecFilters, pointsScale, STATUSES, type RecFilters } from "@/lib/recommendations";
import { requireSession } from "@/lib/session";

import { BackLink, ProjectFrame } from "../project-frame";
import { RecommendationCard } from "./card";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Lang = "en" | "de" | "fr" | "es";

export default function RecommendationsPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]/recommendations">) {
  return (
    <Suspense fallback={<Loading />}>
      <Recommendations params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Recommendations view (recommendations T7, REQ-20..REQ-23): rail, filters, then the ranked cards. */
async function Recommendations({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/recommendations`);
  const [t, tProject, tLang, tEngine, tFilters] = await Promise.all([
    getTranslations("Recommendations"),
    getTranslations("Project"),
    getTranslations("Languages"),
    getTranslations("Engines"),
    getTranslations("Filters"),
  ]);
  const core = await coreFor(session);
  const [project, scans] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", { params: { path: { projectId: id } } }),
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
  const languages = (project.data.languages ?? []) as Lang[];
  const filters = parseRecFilters(query, languages);

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="recommendations">
      <form method="get" className="flex flex-wrap items-end gap-3" aria-label={tFilters("label")}>
        <Select name="status" label={t("filterStatus")} value={filters.status} all={t("filterAll")}
          options={STATUSES.map((s) => ({ value: s, label: t(`status.${s}`) }))} />
        {languages.length > 1 && (
          <Select name="locale" label={tFilters("language")} value={filters.locale} all={tFilters("all")}
            options={languages.map((l) => ({ value: l, label: tLang(l) }))} />
        )}
        <Select name="engine" label={tFilters("engine")} value={filters.engine} all={tFilters("all")}
          options={(["openai", "gemini", "claude"] as const).map((e) => ({ value: e, label: tEngine(e) }))} />
        <button type="submit" className={ui.buttonSecondary}>
          {t("apply")}
        </button>
      </form>
      <Suspense key={JSON.stringify(filters)} fallback={<p role="status" className={`${ui.card} ${ui.muted}`}>{tProject("loading")}</p>}>
        <List core={core} locale={locale} projectId={id} filters={filters} />
      </Suspense>
    </ProjectFrame>
  );
}

function Select({ name, label, value, all, options }: {
  name: string;
  label: string;
  value?: string;
  all: string;
  options: { value: string; label: string }[];
}) {
  const id = `rec-${name}`;
  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-xs text-fg-3">
        {label}
      </label>
      <select id={id} name={name} defaultValue={value ?? ""} className={`${ui.input} py-1 text-sm`}>
        <option value="">{all}</option>
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </div>
  );
}

async function List({ core, locale, projectId, filters }: { core: Core; locale: string; projectId: string; filters: RecFilters }) {
  const [t, view] = await Promise.all([
    getTranslations("Recommendations"),
    core.GET("/v1/projects/{projectId}/recommendations", {
      params: { path: { projectId }, query: filters, header: { "Accept-Language": locale } },
    }),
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
    const key = v.state === "pending" ? "pending" : v.state === "insufficient_data" ? "insufficientData" : "noData";
    return <p className={`${ui.card} ${ui.muted}`}>{t(key)}</p>;
  }
  const items = v.items ?? [];
  const max = pointsScale(items);
  return (
    <section aria-labelledby="rec-heading" className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <h2 id="rec-heading" className={ui.h2}>
          {t("title")}
        </h2>
        <p className={ui.muted}>{t("intro")}</p>
      </div>
      {items.length === 0 ? (
        <p className={`${ui.card} ${ui.muted}`}>{t("empty")}</p>
      ) : (
        <ol className="flex flex-col gap-3">
          {items.map((rec) => (
            <li key={rec.id}>
              <RecommendationCard locale={locale} projectId={projectId} rec={rec} max={max} verification={v.verification ?? false} />
            </li>
          ))}
        </ol>
      )}
      {(v.hiddenByPlan ?? 0) > 0 && <p className={`${ui.card} text-sm text-fg-2`}>{t("hiddenByPlan", { count: v.hiddenByPlan ?? 0 })}</p>}
    </section>
  );
}
