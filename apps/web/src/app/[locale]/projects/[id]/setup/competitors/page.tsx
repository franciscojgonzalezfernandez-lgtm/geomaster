import { getPlan, type PlanId } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { SetupSteps } from "@/components/setup-steps";
import { Tag } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { addCompetitor, deleteCompetitor, detectCompetitors } from "../../actions";
import { CompetitorForm } from "../../brand-forms";
import { BackLink, ProjectFrame } from "../../project-frame";

import { DetectCompetitors } from "./detect";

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
 * Step 2 of the guided first run (onboarding-agent T7, T12; REQ-20, REQ-28): the competitors are detected
 * and stored on arrival, and the user only removes what is wrong. The page only reads; a client
 * component starts the detection, since it is a billed model call. Typing one in is optional.
 */
async function SetupCompetitors({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/setup/competitors`);
  const [t, tProject, tBrands] = await Promise.all([getTranslations("Setup"), getTranslations("Project"), getTranslations("Brands")]);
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
  const competitors = brands.data.competitors ?? [];
  const full = allowed !== null && competitors.length >= allowed;
  const next = `/projects/${id}/setup/scan`;
  const manual = <CompetitorForm action={addCompetitor.bind(null, locale, id)} full={full} />;
  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="competitors" scanNow={false}>
      <section aria-labelledby="setup-heading" className={`${ui.card} flex max-w-3xl flex-col gap-6 p-6`}>
        <SetupSteps current="competitors" />
        <div className="flex flex-col gap-2">
          <h2 id="setup-heading" className={ui.h2}>
            {t("competitors.title")}
          </h2>
          <p className="text-fg-2">{t("competitors.intro")}</p>
        </div>
        {competitors.length === 0 ? (
          <DetectCompetitors detect={detectCompetitors.bind(null, locale, id)}>{manual}</DetectCompetitors>
        ) : (
          <>
            <ul aria-label={t("competitors.found")} className="flex flex-col divide-y divide-line rounded-md border border-line">
              {competitors.map((c) => {
                const domain = c.aliases?.find((a) => a.kind === "domain")?.value;
                return (
                  <li key={c.id} className="flex items-center gap-3 px-3 py-2">
                    <span className="min-w-0 flex-1 truncate font-semibold">{c.name}</span>
                    {domain && <Tag>{domain}</Tag>}
                    <form action={deleteCompetitor.bind(null, locale, id, c.id ?? "")}>
                      <button
                        type="submit"
                        aria-label={tBrands("competitorDeleteLabel", { brand: c.name ?? "" })}
                        title={tBrands("competitorDeleteLabel", { brand: c.name ?? "" })}
                        className="grid size-8 place-items-center rounded-sm text-fg-3 hover:bg-line hover:text-bad"
                      >
                        <Icon name="trash" className="size-4" />
                      </button>
                    </form>
                  </li>
                );
              })}
            </ul>
            {allowed !== null && <p className={ui.muted}>{tBrands("usage", { used: competitors.length, allowed })}</p>}
            {!full && (
              <details>
                <summary className="cursor-pointer text-sm text-fg-2 underline underline-offset-4 hover:text-fg">{t("competitors.addAnother")}</summary>
                <div className="pt-4">{manual}</div>
              </details>
            )}
          </>
        )}
        <div>
          <Link href={next} className={competitors.length > 0 ? ui.buttonPrimary : "text-sm text-fg-2 underline underline-offset-4 hover:text-fg"}>
            {competitors.length > 0 ? t("continue") : t("skip")}
          </Link>
        </div>
      </section>
    </ProjectFrame>
  );
}
