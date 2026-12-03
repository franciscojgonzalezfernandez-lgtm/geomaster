import type { components } from "@geomaster/api-contract";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ui } from "@/components/ui/styles";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { isActiveScan } from "@/lib/scan-errors";
import { requireSession } from "@/lib/session";

import { startScan } from "./actions";
import { OutlookCard } from "./outlook-card";
import { ProjectProblem, ProjectShell } from "./project-shell";
import { ScanButton } from "./scan-controls";

type Scan = components["schemas"]["ScanView"];
type Engine = "openai" | "gemini" | "claude";
type ScanStatus = "queued" | "running" | "completed" | "partial" | "failed";

export default function ProjectPage({ params }: PageProps<"/[locale]/projects/[id]">) {
  return (
    <Suspense fallback={<Loading namespace="Project" />}>
      <Overview params={params} />
    </Suspense>
  );
}

async function Loading({ namespace }: { namespace: "Project" | "Overview" }) {
  const t = await getTranslations(namespace);
  return <p role="status">{t("loading")}</p>;
}

/**
 * Project Overview (specs/dashboard T2): GEO Score outlook card first (REQ-9, REQ-13, REQ-14),
 * then the scan history with per-engine progress (scan-engine REQ-17). Prompts live in their own view.
 */
async function Overview({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}`);
  const core = await coreFor(session);
  const path = { params: { path: { projectId: id } } };
  const [project, prompts, scans] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/prompts", path),
    core.GET("/v1/projects/{projectId}/scans", path),
  ]);
  if (!project.data || !scans.data) return <ProjectProblem notFound={project.response.status === 404} />;

  const active = scans.data.some((s) => isActiveScan(s.status));
  return (
    <ProjectShell
      locale={locale}
      project={project.data}
      scans={scans.data}
      current="overview"
      actions={<ScanButton action={startScan.bind(null, locale, id)} active={active} />}
    >
      <Suspense fallback={<Loading namespace="Overview" />}>
        <OutlookCard core={core} projectId={id} hasPrompts={(prompts.data?.length ?? 0) > 0} scanning={active} />
      </Suspense>
      <ScanList scans={scans.data} />
    </ProjectShell>
  );
}

async function ScanList({ scans }: { scans: Scan[] }) {
  const [t, tEngine, format] = await Promise.all([getTranslations("Project"), getTranslations("Engines"), getFormatter()]);
  return (
    <section aria-labelledby="scans-heading" className="flex flex-col gap-4">
      <h2 id="scans-heading" className={ui.h2}>
        {t("scansTitle")}
      </h2>
      {scans.length === 0 ? (
        <p className={ui.muted}>{t("scansEmpty")}</p>
      ) : (
        <ul className="grid gap-3">
          {scans.map((s) => (
            <li key={s.id} className={ui.card}>
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <span className="font-data text-sm font-medium">
                  {s.createdAt ? format.dateTime(new Date(s.createdAt), { dateStyle: "medium", timeStyle: "short" }) : null}
                </span>
                <span className={ui.chip}>{t(`scanStatus.${(s.status ?? "queued") as ScanStatus}`)}</span>
              </div>
              <p className={`mt-1 ${ui.muted}`}>
                {t("scanProgress", { done: s.unitsDone ?? 0, total: s.unitsTotal ?? 0, failed: s.unitsFailed ?? 0 })}
                {s.costChf != null && ` · ${format.number(s.costChf, { style: "currency", currency: "CHF", maximumFractionDigits: 2 })}`}
              </p>
              <ul className="mt-3 grid gap-2">
                {(s.engines ?? []).map((e) => {
                  const total = e.total ?? 0;
                  const engine = tEngine((e.engine ?? "openai") as Engine);
                  return (
                    <li key={e.engine} className="grid gap-1 text-sm">
                      <div className="flex justify-between gap-2">
                        <span>{engine}</span>
                        <span className={ui.muted}>{t("engineProgress", { done: e.done ?? 0, total, failed: e.failed ?? 0 })}</span>
                      </div>
                      <progress
                        value={(e.done ?? 0) + (e.failed ?? 0)}
                        max={Math.max(total, 1)}
                        aria-label={t("engineProgressLabel", { engine })}
                        className="h-2 w-full accent-you"
                      />
                    </li>
                  );
                })}
              </ul>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
