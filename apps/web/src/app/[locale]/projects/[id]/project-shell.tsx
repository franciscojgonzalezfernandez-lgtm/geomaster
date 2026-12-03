import type { components } from "@geomaster/api-contract";
import { getTranslations } from "next-intl/server";
import type { ReactNode } from "react";

import { ProjectRail } from "@/components/ui/project-rail";
import { ScanStrip } from "@/components/ui/scan-strip";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { isActiveScan } from "@/lib/scan-errors";

import { AutoRefresh } from "./scan-controls";

type Project = components["schemas"]["ProjectResponse"];
type Scan = components["schemas"]["ScanView"];
type Lang = "en" | "de" | "fr" | "es";
type Engine = "openai" | "gemini" | "claude";
export type ProjectView = "overview" | "prompts";

/** Rail, title and live scan strip shared by every project view (specs/dashboard T2, REQ-13). */
export async function ProjectShell({
  locale,
  project,
  scans,
  current,
  actions,
  children,
}: {
  locale: string;
  project: Project;
  scans: Scan[];
  current: ProjectView;
  actions?: ReactNode;
  children: ReactNode;
}) {
  const [t, tLang, tEngine] = await Promise.all([
    getTranslations("Project"),
    getTranslations("Languages"),
    getTranslations("Engines"),
  ]);
  const base = `/${locale}/projects/${project.id}`;
  const languageNames = ((project.languages ?? []) as Lang[]).map((l) => tLang(l)).join(", ");
  const live = scans.find((s) => isActiveScan(s.status));
  return (
    <div className="grid gap-6 min-[860px]:grid-cols-[220px_minmax(0,1fr)]">
      <ProjectRail
        label={t("nav.label")}
        title={project.domain ?? ""}
        meta={languageNames}
        items={[
          { href: base, label: t("nav.overview"), current: current === "overview" },
          { href: `${base}/prompts`, label: t("nav.prompts"), current: current === "prompts" },
        ]}
      />
      <div className="flex min-w-0 flex-col gap-8">
        <AutoRefresh active={live !== undefined} />
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div className="flex flex-col gap-2">
            <Link href="/projects" className={`text-sm text-fg-2 ${ui.link}`}>
              {t("back")}
            </Link>
            <h1 className={ui.h1}>{project.domain}</h1>
            <p className={ui.muted}>{languageNames}</p>
          </div>
          {actions}
        </div>
        {live && (
          <ScanStrip
            status={live.status === "running" ? "running" : "queued"}
            done={live.unitsDone ?? 0}
            total={live.unitsTotal ?? 0}
            failed={live.unitsFailed ?? 0}
            engines={(live.engines ?? []).map((e) => ({
              label: tEngine((e.engine ?? "openai") as Engine),
              done: e.done ?? 0,
              total: e.total ?? 0,
              failed: e.failed ?? 0,
            }))}
          />
        )}
        {children}
      </div>
    </div>
  );
}

/** Project not found or not loadable: same copy on every view. */
export async function ProjectProblem({ notFound }: { notFound: boolean }) {
  const t = await getTranslations("Project");
  if (!notFound) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }
  return (
    <div className="flex flex-col gap-4">
      <h1 className={ui.h1}>{t("notFound")}</h1>
      <Link href="/projects" className={`text-sm text-fg-2 ${ui.link}`}>
        {t("back")}
      </Link>
    </div>
  );
}
