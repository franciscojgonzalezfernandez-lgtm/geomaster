import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { WhiskerRow } from "@/components/ui/data";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref } from "@/lib/answers";
import { artifactsEnabled } from "@/lib/artifacts";
import { technicalCheck } from "@/lib/audit";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { templateArgs, type RecommendationDetail } from "@/lib/recommendations";
import { requireSession } from "@/lib/session";

import { BackLink, ProjectFrame } from "../../project-frame";
import { RecommendationCard } from "../card";
import { ArtifactsPanel } from "./artifacts-panel";

type Presence = NonNullable<NonNullable<RecommendationDetail["verification"]>["before"]>;

export default function RecommendationPage({ params }: PageProps<"/[locale]/projects/[id]/recommendations/[recommendationId]">) {
  return (
    <Suspense fallback={<Loading />}>
      <Recommendation params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** One recommendation (recommendations T7, REQ-20..REQ-23): text, evidence, affected prompts, verification. */
async function Recommendation({ params }: { params: Promise<{ id: string; recommendationId: string }> }) {
  const { id, recommendationId } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/recommendations/${recommendationId}`);
  const [t, tProject, tEngine, tTopic] = await Promise.all([
    getTranslations("Recommendations"),
    getTranslations("Project"),
    getTranslations("Engines"),
    getTranslations("Project.topics"),
  ]);
  const core = await coreFor(session);
  const [project, scans, rec, list, artifacts] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", { params: { path: { projectId: id } } }),
    core.GET("/v1/projects/{projectId}/recommendations/{recommendationId}", {
      params: { path: { projectId: id, recommendationId }, header: { "Accept-Language": locale } },
    }),
    core.GET("/v1/projects/{projectId}/recommendations", {
      params: { path: { projectId: id }, header: { "Accept-Language": locale } },
    }),
    artifactsEnabled()
      ? core.GET("/v1/projects/{projectId}/recommendations/{recommendationId}/artifacts", {
          params: { path: { projectId: id, recommendationId } },
        })
      : Promise.resolve(undefined),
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
  const base = `/projects/${id}`;
  const back = (
    <Link href={`${base}/recommendations`} className={`${ui.link} text-sm`}>
      {t("back")}
    </Link>
  );
  const d = rec.data;
  if (!d?.summary) {
    return (
      <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="recommendations">
        <p role={rec.response.status === 404 ? undefined : "alert"} className={rec.response.status === 404 ? ui.muted : ui.error}>
          {t(rec.response.status === 404 ? "notFound" : "loadError")}
        </p>
        {back}
      </ProjectFrame>
    );
  }
  const s = d.summary;
  const model = s.textSource === "model";
  const args = templateArgs(s.target, { topic: (x) => tTopic(x as never), engine: (x) => tEngine(x as never) });
  const type = s.type ?? "technical";
  const check = technicalCheck(s.type, s.target);
  const why = model && d.whyItMatters ? d.whyItMatters : check ? t(`technicalChecks.${check}.why`) : t(`types.${type}.why`, args);
  const start = model && d.startHere ? d.startHere : check ? t(`technicalChecks.${check}.start`) : t(`types.${type}.start`, args);
  const max = Math.max(8, Math.ceil((s.pointsHigh ?? 0) / 4) * 4);
  const v = d.verification;

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="recommendations">
      {back}
      <RecommendationCard locale={locale} projectId={id} rec={s} max={max} verification={list.data?.verification ?? false} headingLevel={2} />

      <section aria-labelledby="rec-why" className={`${ui.card} flex flex-col gap-3`}>
        <h2 id="rec-why" className={ui.h2}>
          {t("whyItMatters")}
        </h2>
        <p className="text-sm text-fg-2">{why}</p>
        <h3 className="text-base font-semibold text-fg">{t("startHere")}</h3>
        <p className="text-sm text-fg-2">{start}</p>
        {!model && <p className={ui.muted}>{t("templateNote")}</p>}
        {(d.assumptions ?? []).length > 0 && (
          <>
            <h3 className="text-base font-semibold text-fg">{t("assumptions")}</h3>
            <ul className="list-disc pl-5 text-sm text-fg-2">
              {d.assumptions?.map((a) => <li key={a}>{a}</li>)}
            </ul>
          </>
        )}
      </section>

      {artifacts?.data && <ArtifactsPanel locale={locale} projectId={id} recommendationId={recommendationId} list={artifacts.data} />}

      {v && check && (
        <section aria-labelledby="rec-verify" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="rec-verify" className={ui.h2}>
            {t("verification")}
          </h2>
          <p className="text-sm text-fg-2">{t(`verificationByAudit.${v.outcome ?? "waiting"}`)}</p>
        </section>
      )}

      {v?.before && !check && (
        <section aria-labelledby="rec-verify" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="rec-verify" className={ui.h2}>
            {t("verification")}
          </h2>
          <PresenceRow label={t("before")} p={v.before} />
          {v.after && <PresenceRow label={t("after")} p={v.after} />}
          <p className="text-sm text-fg-2">
            {t(`outcome.${v.outcome ?? "waiting"}`)} {(v.scans ?? 0) > 0 && t("verificationNote", { scans: v.scans ?? 0 })}
          </p>
        </section>
      )}

      {(d.evidence ?? []).length > 0 && (
        <section aria-labelledby="rec-evidence" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="rec-evidence" className={ui.h2}>
            {t("evidence")}
          </h2>
          <ul className="flex flex-col gap-3">
            {d.evidence?.map((e, i) => (
              <li key={`${e.unitId}-${i}`} className="flex flex-col gap-1">
                {e.promptText && <p className="text-xs text-fg-3">{e.promptText}</p>}
                <blockquote className="border-l-2 border-line-2 pl-3 text-sm text-fg-2">
                  {t("evidenceFrom", { engine: tEngine(e.engine ?? "openai"), text: e.quote ?? "" })}
                </blockquote>
              </li>
            ))}
          </ul>
        </section>
      )}

      {(d.affectedPrompts ?? []).length > 0 && (
        <section aria-labelledby="rec-prompts" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="rec-prompts" className={ui.h2}>
            {t("affectedPrompts")}
          </h2>
          <ul className="flex flex-col divide-y divide-line">
            {d.affectedPrompts?.map((a) => (
              <li key={`${a.promptId}-${a.engine}-${a.locale}`} className="flex flex-wrap items-baseline justify-between gap-2 py-2 text-sm">
                <span className="min-w-0 text-fg">{a.text}</span>
                <span className="flex items-baseline gap-3">
                  <span className="font-data text-xs text-fg-3">
                    {tEngine(a.engine ?? "openai")} · {t("affectedRow", { hits: a.ownNamed ?? 0, answers: a.answers ?? 0 })}
                  </span>
                  <Link
                    href={answersHref(base, { promptId: a.promptId, engine: a.engine, locale: a.locale })}
                    className={`${ui.link} text-xs`}
                  >
                    {t("seeAnswers")}
                  </Link>
                </span>
              </li>
            ))}
          </ul>
        </section>
      )}

      {(d.citedDomains ?? []).length > 0 && (
        <section aria-labelledby="rec-cited" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="rec-cited" className={ui.h2}>
            {t("citedDomains")}
          </h2>
          <ul className="flex flex-wrap gap-2">
            {d.citedDomains?.map((c) => (
              <li key={c} className={ui.chip}>
                {c}
              </li>
            ))}
          </ul>
        </section>
      )}
    </ProjectFrame>
  );
}

function PresenceRow({ label, p }: { label: string; p: Presence }) {
  const pct = (x?: number) => (x === undefined ? undefined : x * 100);
  return (
    <WhiskerRow
      label={label}
      sub={`${p.hits ?? 0} / ${p.n ?? 0}`}
      value={pct(p.value) ?? 0}
      low={pct(p.low)}
      high={pct(p.high)}
      kind="percent"
    />
  );
}
