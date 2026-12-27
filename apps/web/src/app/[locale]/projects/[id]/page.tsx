import type { components } from "@geomaster/api-contract";
import { getPlan } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { InsufficientData, RangeStat } from "@/components/ui/data";
import { Outlook } from "@/components/ui/outlook";
import { ui } from "@/components/ui/styles";
import { Badge, Tag } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { parseFilters, periodFrom, scoreQuery, type Filters } from "@/lib/filters";
import { currentLocale } from "@/lib/locale";
import { outlookSeries, windowNotes } from "@/lib/overview";
import { pointsScale } from "@/lib/recommendations";
import { isActiveScan } from "@/lib/scan-errors";
import { requireSession } from "@/lib/session";
import { billingEnabled } from "@/lib/stripe";

import { PlanOptions } from "../../settings/billing/plan-options";

import { startScan } from "./actions";
import { AuditCard } from "./audit-card";
import { Breakdown } from "./breakdown";
import { FilterBar } from "./filter-bar";
import { BackLink, ProjectFrame } from "./project-frame";
import { RecommendationCard } from "./recommendations/card";
import { ScanButton } from "./scan-controls";

type Change = components["schemas"]["Change"];
type Engine = "openai" | "gemini" | "claude";
type Core = Awaited<ReturnType<typeof coreFor>>;

export default function OverviewPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]">) {
  return (
    <Suspense fallback={<Loading />}>
      <Overview params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Overview (dashboard T2): rail and title paint first, the outlook card streams in (REQ-21). */
async function Overview({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}`);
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
  const active = scans.data.some((s) => isActiveScan(s.status));
  const languages = (project.data.languages ?? []) as ("en" | "de" | "fr" | "es")[];
  const filters = parseFilters(query, languages);

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="overview">
      <FilterBar
        filters={filters}
        languages={languages.map((l) => ({ value: l, label: tLang(l) }))}
        engineNames={{ openai: tEngine("openai"), gemini: tEngine("gemini"), claude: tEngine("claude") }}
      />
      <Suspense key={JSON.stringify(filters)} fallback={<CardLoading />}>
        <OutlookCard core={core} locale={locale} projectId={id} active={active} firstScan={scans.data.length === 0} filters={filters} />
      </Suspense>
      <Suspense fallback={<CardLoading />}>
        <Opportunities core={core} locale={locale} projectId={id} />
      </Suspense>
      <Suspense fallback={null}>
        <AuditCard core={core} locale={locale} projectId={id} />
      </Suspense>
      {scans.data.some((s) => s.status === "completed" || s.status === "partial") && (
        <Suspense fallback={null}>
          <UpgradeShowcase core={core} locale={locale} />
        </Suspense>
      )}
    </ProjectFrame>
  );
}

/**
 * After the free scan (billing T14, REQ-36): what each paid plan adds to what was just measured. Free
 * accounts only; the plan cards are the ones on the billing page, so every value comes from plans.json.
 */
async function UpgradeShowcase({ core, locale }: { core: Core; locale: string }) {
  const [t, account] = await Promise.all([getTranslations("Upgrade"), core.GET("/v1/account")]);
  if (!account.data || (account.data.planId ?? "free") !== "free") return null;
  const free = getPlan("free");
  return (
    <section aria-labelledby="upgrade-heading" className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <h2 id="upgrade-heading" className={ui.h2}>
          {t("title")}
        </h2>
        <p className="flex flex-wrap items-center gap-2 text-sm text-fg-2">
          {t("measured")}
          <Tag>{t("engines", { count: free.engines })}</Tag>
          <Tag>{t("languages", { count: free.languages })}</Tag>
          <Tag>{t("once")}</Tag>
        </p>
      </div>
      <PlanOptions current="free" interval="month" switchable={false} canBuy={billingEnabled()} locale={locale} headless />
    </section>
  );
}

/** Top 3 open recommendations as "Opportunities" (recommendations T8, REQ-22); "3 of N" when the plan hides some. */
async function Opportunities({ core, locale, projectId }: { core: Core; locale: string; projectId: string }) {
  const [t, view] = await Promise.all([
    getTranslations("Recommendations"),
    core.GET("/v1/projects/{projectId}/recommendations", {
      params: { path: { projectId }, query: { status: "open" }, header: { "Accept-Language": locale } },
    }),
  ]);
  const v = view.data;
  // No run yet or too few answers: the Outlook card already explains the state; stay quiet here.
  if (!v || v.state !== "ready" || (v.items ?? []).length === 0) return null;
  const items = v.items ?? [];
  const top = items.slice(0, 3);
  const hidden = v.hiddenByPlan ?? 0;
  const max = pointsScale(top);
  return (
    <section aria-labelledby="opportunities-heading" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="opportunities-heading" className={ui.h2}>
          {t("opportunities")}
        </h2>
        <Link href={`/projects/${projectId}/recommendations`} className={`${ui.link} text-sm`}>
          {t("back")}
        </Link>
      </div>
      <ol className="flex flex-col gap-3">
        {top.map((rec) => (
          <li key={rec.id}>
            <RecommendationCard locale={locale} projectId={projectId} rec={rec} max={max} verification={v.verification ?? false} />
          </li>
        ))}
      </ol>
      {hidden > 0 && (
        <p className={`${ui.card} text-sm text-fg-2`}>
          {t("shownOf", { shown: top.length, total: items.length + hidden })} · {t("hiddenByPlan", { count: hidden })}
        </p>
      )}
    </section>
  );
}

async function CardLoading() {
  const t = await getTranslations("Overview");
  return (
    <p role="status" className={`${ui.card} ${ui.muted}`}>
      {t("loading")}
    </p>
  );
}

/** GEO Score with its range (REQ-9, REQ-12), the outlook plume, the empty state (REQ-13) and window notes (REQ-14). */
async function OutlookCard({
  core,
  locale,
  projectId,
  active,
  firstScan,
  filters,
}: {
  core: Core;
  locale: string;
  projectId: string;
  active: boolean;
  /** No scan yet: the empty state offers it here; later ones start from the header. */
  firstScan: boolean;
  filters: Filters;
}) {
  const from = periodFrom(filters.period, new Date());
  const [t, tEngine, format, summary, history] = await Promise.all([
    getTranslations("Overview"),
    getTranslations("Engines"),
    getFormatter(),
    core.GET("/v1/projects/{projectId}/score", { params: { path: { projectId }, query: scoreQuery(filters) } }),
    core.GET("/v1/projects/{projectId}/score/history", { params: { path: { projectId }, query: from ? { from } : {} } }),
  ]);

  if (!summary.data) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  const s = summary.data;

  if (s.state !== "ready") {
    const scanning = s.state === "scanning" || active;
    return (
      <section aria-labelledby="outlook-heading" className={`${ui.card} flex flex-col items-start gap-3`}>
        <h2 id="outlook-heading" className={ui.h2}>
          {t("emptyTitle")}
        </h2>
        <p className={ui.muted}>{scanning ? t("emptyScanning") : t("emptyBody")}</p>
        {!scanning && firstScan && <ScanButton action={startScan.bind(null, locale, projectId)} active={active} firstScan />}
      </section>
    );
  }

  const score = s.score ?? {};
  const notes = windowNotes(s);
  const describe = (changes: Change[]) =>
    changes
      .map((c) =>
        c.kind === "model"
          ? t("markers.model", { engine: tEngine((c.engine ?? "openai") as Engine), from: c.from ?? "", to: c.to ?? "" })
          : t(`markers.${c.kind ?? "formula"}`, { from: c.from ?? "", to: c.to ?? "" }),
      )
      .join("; ");
  const series = history.data
    ? outlookSeries(history.data, (at) => format.dateTime(new Date(at), { day: "numeric", month: "short" }), describe)
    : undefined;

  return (
    <>
    <section aria-labelledby="outlook-heading" className={`${ui.card} grid gap-8 min-[1100px]:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]`}>
      <div className="flex flex-col gap-4">
        <h2 id="outlook-heading" className={ui.h2}>
          {t("title")}
        </h2>
        {score.sufficient && score.value != null && score.low != null && score.high != null ? (
          <RangeStat value={score.value} low={score.low} high={score.high} label={t("scoreLabel")} />
        ) : (
          <InsufficientData count={score.n ?? s.answers ?? 0} min={s.minAnswers ?? undefined} />
        )}
        <p className="flex flex-wrap items-center gap-x-4 gap-y-1" title={t("basedOn", { answers: s.answers ?? 0, scans: s.window?.length ?? 0 })}>
          <span className="sr-only">{t("basedOn", { answers: s.answers ?? 0, scans: s.window?.length ?? 0 })}</span>
          <span aria-hidden="true" className="inline-flex items-center gap-1 font-data text-xs text-fg-2">
            <Icon name="answers" className="size-3.5" />
            {format.number(s.answers ?? 0)}
          </span>
          <span aria-hidden="true" className="inline-flex items-center gap-1 font-data text-xs text-fg-2">
            <Icon name="scans" className="size-3.5" />
            {s.window?.length ?? 0}
          </span>
        </p>
        {notes.partialScans > 0 && (
          <p className="flex flex-wrap items-center gap-2 text-sm">
            <Badge tone="warn">{t("partialScans", { count: notes.partialScans })}</Badge>
            <Link href={`/projects/${projectId}/prompts#scans-heading`} className={`text-fg-2 ${ui.link}`}>
              {t("partialScansWhy")}
            </Link>
          </p>
        )}
        {notes.withoutData > 0 && (
          <p>
            <Badge tone="neutral">{t("withoutData", { count: notes.withoutData })}</Badge>
          </p>
        )}
      </div>
      <div className="flex min-w-0 flex-col gap-3">
        <h3 className="text-sm font-semibold tracking-wide text-fg-2 uppercase">{t("outlookTitle")}</h3>
        {!series ? (
          <p className={ui.muted}>{t("historyError")}</p>
        ) : series.points.length < 2 ? (
          <p className={ui.muted}>{history.data?.historyMonths === 0 ? t("latestOnly") : t("trendAfterSecond")}</p>
        ) : (
          <Outlook points={series.points} markers={series.markers} projection={series.projection} />
        )}
        {history.data?.limitedByPlan && <p className={ui.muted}>{t("limitedByPlan")}</p>}
      </div>
    </section>
    <Breakdown summary={s} base={`/projects/${projectId}`} scope={scoreQuery(filters)} />
    </>
  );
}
