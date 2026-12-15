import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge, STRIPE } from "@/components/ui/badge";
import { IconTile } from "@/components/ui/icons";
import { SetupSteps } from "@/components/setup-steps";
import { ui } from "@/components/ui/styles";
import { profileValues } from "@/lib/business-profile";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { confirmProfile, inferProfile } from "../actions";
import { BackLink, ProjectFrame } from "../project-frame";

import { InferProfile, ProfileForm } from "./profile-form";

export default function ProfilePage({ params }: PageProps<"/[locale]/projects/[id]/profile">) {
  return (
    <Suspense fallback={<Loading />}>
      <ProfileDetail params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/**
 * Business profile (onboarding-agent T11, REQ-18): the step after creating a project, and the place to
 * correct it later. The page only reads; inference runs in an action, since it costs a model call.
 */
async function ProfileDetail({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/profile`);
  const [t, tProject] = await Promise.all([getTranslations("BusinessProfile"), getTranslations("Project")]);
  const core = await coreFor(session);
  const path = { params: { path: { projectId: id } } };
  const [project, scans, stored] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", path),
    core.GET("/v1/projects/{projectId}/profile", path),
  ]);

  if (project.response.status === 404) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className={ui.h1}>{tProject("notFound")}</h1>
        <BackLink label={tProject("back")} />
      </div>
    );
  }
  if (!project.data || !scans.data || !stored.data) {
    return (
      <p role="alert" className={ui.error}>
        {tProject("loadError")}
      </p>
    );
  }

  const profile = stored.data.profile;
  const confirmed = profile?.confirmed ?? false;
  // A project that has never been scanned is still in its guided first run (T7): the next step is competitors.
  const setup = !confirmed && scans.data.length === 0;
  const next = setup ? `/projects/${id}/setup/competitors` : `/projects/${id}`;
  const form = { action: confirmProfile.bind(null, locale, id, confirmed ? null : next), skipHref: next };
  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="profile">
      <section aria-labelledby="profile-heading" className={`${ui.card} ${STRIPE[!profile ? "neutral" : confirmed ? "good" : "warn"]} flex max-w-3xl flex-col gap-6 p-6`}>
        {setup && <SetupSteps current="profile" />}
        <div className="flex items-start gap-3">
          <IconTile name="domains" />
          <div className="flex min-w-0 flex-col gap-1.5">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <h2 id="profile-heading" className={ui.h2}>
                {confirmed ? t("title") : t("confirmTitle")}
              </h2>
              {profile && (
                <Badge tone={confirmed ? "good" : "warn"} icon={confirmed ? "check" : undefined}>
                  {t(confirmed ? "stateConfirmed" : "statePending")}
                </Badge>
              )}
            </div>
            <p className={ui.muted}>{t("intro")}</p>
          </div>
        </div>
        {profile ? (
          <ProfileForm
            {...form}
            initial={profileValues(profile)}
            confirmed={confirmed}
            notice={confirmed ? undefined : profile.siteRead ? t("fromSite", { domain: project.data.domain ?? "" }) : t("siteNotRead")}
          />
        ) : (
          <InferProfile {...form} infer={inferProfile.bind(null, locale, id)} domain={project.data.domain ?? ""} />
        )}
      </section>
    </ProjectFrame>
  );
}
