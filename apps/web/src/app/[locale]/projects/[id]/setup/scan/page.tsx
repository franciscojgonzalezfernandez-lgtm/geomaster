import { getPlan, type PlanId } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { SetupSteps } from "@/components/setup-steps";
import { Badge, Tag } from "@/components/ui/badge";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { isActiveScan } from "@/lib/scan-errors";
import { requireSession } from "@/lib/session";

import { startFirstScan } from "../../actions";
import { BackLink, ProjectFrame } from "../../project-frame";
import { ScanButton } from "../../scan-controls";

type Lang = "en" | "de" | "fr" | "es";

export default function SetupScanPage({ params }: PageProps<"/[locale]/projects/[id]/setup/scan">) {
  return (
    <Suspense fallback={<Loading />}>
      <SetupScan params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/**
 * Step 3 of the guided first run (onboarding-agent T7, REQ-20): what will be measured, and one button.
 * The scan writes the prompts itself when there are none (REQ-21), so no prompt step is needed.
 */
async function SetupScan({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/setup/scan`);
  const [t, tProject, tLang, tUpgrade] = await Promise.all([
    getTranslations("Setup"),
    getTranslations("Project"),
    getTranslations("Languages"),
    getTranslations("Upgrade"),
  ]);
  const core = await coreFor(session);
  const path = { params: { path: { projectId: id } } };
  const [project, scans, brands, account] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", path),
    core.GET("/v1/projects/{projectId}/brands", path),
    core.GET("/v1/account"),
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

  const plan = getPlan((account.data?.planId ?? "free") as PlanId);
  const rivals = brands.data?.competitors?.length ?? 0;
  const running = scans.data.some((s) => isActiveScan(s.status));
  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="overview" scanNow={false}>
      <section aria-labelledby="setup-heading" className={`${ui.card} flex max-w-3xl flex-col gap-6 p-6`}>
        <SetupSteps current="scan" />
        <div className="flex flex-col gap-2">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h2 id="setup-heading" className={ui.h2}>
              {t("scan.title")}
            </h2>
            {plan.id === "free" && (
              <Badge tone="good" icon="check">
                {tUpgrade("freeScan")}
              </Badge>
            )}
          </div>
          <p className="text-fg-2">{t("scan.intro")}</p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          {((project.data.languages ?? []) as Lang[]).map((l) => (
            <Tag key={l} title={tLang(l)}>
              {l.toUpperCase()}
            </Tag>
          ))}
          <Tag>{t("scan.engines", { count: plan.engines })}</Tag>
          <Tag>{t("scan.rivals", { count: rivals })}</Tag>
        </div>
        <div className="flex flex-wrap items-start gap-4">
          <ScanButton action={startFirstScan.bind(null, locale, id)} active={running} firstScan />
          <Link href={`/projects/${id}`} className="py-2 text-sm text-fg-2 underline underline-offset-4 hover:text-fg">
            {t("later")}
          </Link>
        </div>
      </section>
    </ProjectFrame>
  );
}
