import { getPlan, type PlanId } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { SetupSteps } from "@/components/setup-steps";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { addCompetitor, addSuggestedCompetitors, suggestCompetitors } from "../../actions";
import { CompetitorForm } from "../../brand-forms";
import { CompetitorSuggestionsPanel } from "../../competitor-suggestions";
import { BackLink, ProjectFrame } from "../../project-frame";

export default function SetupCompetitorsPage({ params }: PageProps<"/[locale]/projects/[id]/setup/competitors">) {
  return (
    <Suspense fallback={<Loading />}>
      <SetupCompetitors params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/**
 * Step 2 of the guided first run (onboarding-agent T7, REQ-20): competitors are proposed on arrival and
 * the user ticks the ones to track. The page only reads; the panel asks for the proposals, since that
 * is a billed model call. Skipping is always possible.
 */
async function SetupCompetitors({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/setup/competitors`);
  const [t, tProject] = await Promise.all([getTranslations("Setup"), getTranslations("Project")]);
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
  if (!project.data || !scans.data || !brands.data) {
    return (
      <p role="alert" className={ui.error}>
        {tProject("loadError")}
      </p>
    );
  }

  const allowed = getPlan((account.data?.planId ?? "free") as PlanId).competitorsPerDomain;
  const tracked = brands.data.competitors?.length ?? 0;
  const full = allowed !== null && tracked >= allowed;
  const next = `/projects/${id}/setup/scan`;
  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="competitors">
      <section aria-labelledby="setup-heading" className={`${ui.card} flex max-w-3xl flex-col gap-6 p-6`}>
        <SetupSteps current="competitors" />
        <div className="flex flex-col gap-2">
          <h2 id="setup-heading" className={ui.h2}>
            {t("competitors.title")}
          </h2>
          <p className="text-fg-2">{t("competitors.intro")}</p>
        </div>
        <CompetitorSuggestionsPanel
          suggest={suggestCompetitors.bind(null, locale, id)}
          add={addSuggestedCompetitors.bind(null, locale, id)}
          full={full}
          auto
          doneHref={next}
        />
        <CompetitorForm action={addCompetitor.bind(null, locale, id)} full={full} />
        <div>
          <Link href={next} className="text-sm text-fg-2 underline underline-offset-4 hover:text-fg">
            {tracked > 0 ? t("continue") : t("skip")}
          </Link>
        </div>
      </section>
    </ProjectFrame>
  );
}
