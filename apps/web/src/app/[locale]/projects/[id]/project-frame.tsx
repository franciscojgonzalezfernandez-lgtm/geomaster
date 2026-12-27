import type { components } from "@geomaster/api-contract";
import { getTranslations } from "next-intl/server";
import { Suspense, type ReactNode } from "react";

import { ProjectRail } from "@/components/ui/project-rail";
import { ScanStrip } from "@/components/ui/scan-strip";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import type { AppLocale } from "@/i18n/routing";
import { isActiveScan } from "@/lib/scan-errors";

import { AutoRefresh } from "./scan-controls";
import { ScanNow } from "./scan-now";

type Project = components["schemas"]["ProjectResponse"];
type Scan = components["schemas"]["ScanView"];
type Lang = "en" | "de" | "fr" | "es";
type Engine = "openai" | "gemini" | "claude";

/** Rail, title, "Scan now" and live scan strip shared by every project view (dashboard REQ-13, REQ-16; scan-engine REQ-23). */
export async function ProjectFrame({
  locale,
  project,
  scans,
  current,
  scanNow = true,
  children,
}: {
  locale: AppLocale;
  project: Project;
  scans: Scan[];
  current: "overview" | "prompts" | "competitors" | "cited" | "recommendations" | "answers" | "profile";
  /** Off in the guided first run, which has its own scan step. */
  scanNow?: boolean;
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
    // Flex, not grid, under `rail:`: a sticky grid item cannot leave its own row, so the tabs would not pin.
    <div className="flex flex-col gap-6 rail:grid rail:grid-cols-[220px_minmax(0,1fr)]">
      <ProjectRail
        label={t("nav.label")}
        title={project.domain ?? ""}
        meta={languageNames}
        items={[
          { href: base, label: t("nav.overview"), current: current === "overview" },
          { href: `${base}/prompts`, label: t("nav.prompts"), current: current === "prompts" },
          { href: `${base}/competitors`, label: t("nav.competitors"), current: current === "competitors" },
          { href: `${base}/cited`, label: t("nav.cited"), current: current === "cited" },
          { href: `${base}/recommendations`, label: t("nav.recommendations"), current: current === "recommendations" },
          { href: `${base}/answers`, label: t("nav.answers"), current: current === "answers" },
          { href: `${base}/profile`, label: t("nav.profile"), current: current === "profile" },
        ]}
      />
      <div className="flex min-w-0 flex-col gap-8">
        <AutoRefresh active={live !== undefined} />
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div className="flex min-w-0 flex-col gap-2">
            <BackLink label={t("back")} />
            <h1 className={ui.h1}>{project.domain}</h1>
            <p className={ui.muted}>{languageNames}</p>
          </div>
          {/* Before the first scan the page body offers it; while one runs, the live strip replaces it. */}
          {scanNow && scans.length > 0 && !live && project.id && (
            <Suspense fallback={null}>
              <ScanNow locale={locale} projectId={project.id} scans={scans} />
            </Suspense>
          )}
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

export function BackLink({ label }: { label: string }) {
  return (
    <Link href="/projects" className={`text-sm text-fg-2 ${ui.link}`}>
      {label}
    </Link>
  );
}
