import type { components } from "@geomaster/api-contract";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { WhiskerScale } from "@/components/ui/data";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, type AnswerFilters } from "@/lib/answers";
import { coreFor } from "@/lib/core";
import { parseFilters, scoreQuery } from "@/lib/filters";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { BrandsEditor } from "../brands-editor";
import { EstimateRow } from "../estimate-row";
import { FilterBar } from "../filter-bar";
import { BackLink, ProjectFrame } from "../project-frame";

type Core = Awaited<ReturnType<typeof coreFor>>;
type Figures = components["schemas"]["Figures"];
type Slice = components["schemas"]["Slice"];
type Engine = "openai" | "gemini" | "claude";
type Lang = "en" | "de" | "fr" | "es";

export default function CompetitorsPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]/competitors">) {
  return (
    <Suspense fallback={<Loading />}>
      <Competitors params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Competitors view (dashboard T7, REQ-16, FR-DSH-03): rail, filters, then the brand figures stream in. */
async function Competitors({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/competitors`);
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

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="competitors">
      <FilterBar
        filters={filters}
        languages={languages.map((l) => ({ value: l, label: tLang(l) }))}
        engineNames={{ openai: tEngine("openai"), gemini: tEngine("gemini"), claude: tEngine("claude") }}
        showPeriod={false}
      />
      <Suspense key={JSON.stringify(filters)} fallback={<p role="status" className={`${ui.card} ${ui.muted}`}>{t("loading")}</p>}>
        <Brands core={core} projectId={id} base={`/projects/${id}`} scope={scoreQuery(filters)} />
      </Suspense>
      <Suspense fallback={<p role="status" className={`${ui.card} ${ui.muted}`}>{t("loading")}</p>}>
        <BrandsEditor core={core} locale={locale} projectId={id} />
      </Suspense>
    </ProjectFrame>
  );
}

async function Brands({ core, projectId, base, scope }: { core: Core; projectId: string; base: string; scope: AnswerFilters }) {
  const [t, tEngine, tLang, format, view] = await Promise.all([
    getTranslations("CompetitorsView"),
    getTranslations("Engines"),
    getTranslations("Languages"),
    getFormatter(),
    core.GET("/v1/projects/{projectId}/score/competitors", { params: { path: { projectId }, query: scope } }),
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
  const pct = (x: number) => format.number(x / 100, { style: "percent", maximumFractionDigits: 1 });
  const cell = (e: Figures["mentionRate"]) =>
    e?.sufficient && e.value != null && e.low != null && e.high != null
      ? `${pct(e.value)} (${pct(e.low)}–${pct(e.high)})`
      : t("insufficientCell", { count: e?.n ?? 0 });
  const position = (f: Figures | undefined) =>
    f?.meanPosition != null ? format.number(f.meanPosition, { maximumFractionDigits: 1 }) : "—";
  const sliceName = (s: Slice, by: "engine" | "locale") => (by === "engine" ? tEngine(s.key as Engine) : tLang(s.key as Lang));

  return (
    <ul className="flex flex-col gap-6">
      {(v.brands ?? []).map((b) => {
        const label = b.kind === "own" ? t("you", { brand: b.name ?? "" }) : (b.name ?? "");
        return (
          <li key={b.brandId} className={`${ui.card} flex flex-col gap-4`}>
            <h2 className={`${ui.h2} flex flex-wrap items-baseline gap-2`}>
              {label}
              {b.overall?.meanPosition != null && (
                <span className="font-data text-sm font-normal text-fg-3">{t("meanPosition", { position: position(b.overall) })}</span>
              )}
            </h2>
            <div className="flex flex-col gap-3">
              <EstimateRow label={t("mentionRate")} sub={t("mentions", { count: b.overall?.mentions ?? 0 })} estimate={b.overall?.mentionRate} min={min} />
              <EstimateRow label={t("share")} estimate={b.overall?.share} min={min} />
              <WhiskerScale />
            </div>
            {(["engine", "locale"] as const).map((by) => {
              const slices = (by === "engine" ? b.byEngine : b.byLocale) ?? [];
              if (slices.length === 0) return null;
              return (
                <div key={by} className="overflow-x-auto">
                  <table className="w-full min-w-[32rem] text-left text-sm">
                    <caption className="mb-1 text-left text-xs font-semibold tracking-wide text-fg-2 uppercase">
                      {t(by === "engine" ? "byEngine" : "byLocale")}
                    </caption>
                    <thead className="text-xs text-fg-3">
                      <tr>
                        <th scope="col" className="py-1 pr-3 font-normal">{t(by === "engine" ? "engine" : "language")}</th>
                        <th scope="col" className="py-1 pr-3 font-normal">{t("mentionRate")}</th>
                        <th scope="col" className="py-1 pr-3 font-normal">{t("share")}</th>
                        <th scope="col" className="py-1 font-normal">{t("position")}</th>
                      </tr>
                    </thead>
                    <tbody className="font-data">
                      {slices.map((s) => (
                        <tr key={s.key} className="border-t border-line">
                          <th scope="row" className="py-1.5 pr-3 font-sans font-medium">
                            <Link
                              href={answersHref(base, { ...scope, [by]: s.key, brandId: b.brandId })}
                              className={`text-fg ${ui.link}`}
                            >
                              {sliceName(s, by)}
                            </Link>
                          </th>
                          <td className="py-1.5 pr-3">{cell(s.figures?.mentionRate)}</td>
                          <td className="py-1.5 pr-3">{cell(s.figures?.share)}</td>
                          <td className="py-1.5">{position(s.figures)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              );
            })}
            <Link href={answersHref(base, { ...scope, brandId: b.brandId })} className={`text-sm text-fg-2 ${ui.link}`}>
              {t("answers", { brand: b.name ?? "" })}
            </Link>
          </li>
        );
      })}
    </ul>
  );
}
