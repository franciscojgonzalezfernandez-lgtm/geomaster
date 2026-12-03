import type { components } from "@geomaster/api-contract";
import { getPlan, type PlanId } from "@geomaster/plans";
import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { ui } from "@/components/ui/styles";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { isActiveScan, TOPICS, type Topic } from "@/lib/scan-errors";
import { requireSession } from "@/lib/session";

import { addPrompt, deletePrompt, startScan } from "../actions";
import { ProjectProblem, ProjectShell } from "../project-shell";
import { PromptForm } from "../prompt-form";
import { ScanButton } from "../scan-controls";

type Prompt = components["schemas"]["PromptResponse"];
type Lang = "en" | "de" | "fr" | "es";

export default function PromptsPage({ params }: PageProps<"/[locale]/projects/[id]/prompts">) {
  return (
    <Suspense fallback={<Loading />}>
      <Prompts params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Prompts view (specs/dashboard T2 stub): prompt management moved here from the Overview (REQ-1, REQ-2). */
async function Prompts({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/prompts`);
  const [t, tLang] = await Promise.all([getTranslations("Project"), getTranslations("Languages")]);
  const core = await coreFor(session);
  const path = { params: { path: { projectId: id } } };
  const [project, prompts, scans, account] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/prompts", path),
    core.GET("/v1/projects/{projectId}/scans", path),
    core.GET("/v1/account"),
  ]);
  if (!project.data || !prompts.data || !scans.data) return <ProjectProblem notFound={project.response.status === 404} />;

  const languages = (project.data.languages ?? []) as Lang[];
  const promptCap = getPlan((account.data?.planId ?? "free") as PlanId).prompts;
  const list = prompts.data;
  const byTopic = (topic: Topic) => list.filter((q) => q.topic === topic);

  return (
    <ProjectShell
      locale={locale}
      project={project.data}
      scans={scans.data}
      current="prompts"
      actions={<ScanButton action={startScan.bind(null, locale, id)} active={scans.data.some((s) => isActiveScan(s.status))} />}
    >
      <section aria-labelledby="prompts-heading" className="flex flex-col gap-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 id="prompts-heading" className={ui.h2}>
            {t("promptsTitle")}
          </h2>
          {promptCap !== null && <p className={ui.muted}>{t("promptsUsage", { used: list.length, allowed: promptCap })}</p>}
        </div>
        <PromptForm
          action={addPrompt.bind(null, locale, id)}
          languages={languages.map((l) => ({ code: l, name: tLang(l) }))}
          defaultLanguage={languages.includes(locale) ? locale : (languages[0] ?? locale)}
        />
        {list.length === 0 ? (
          <p className={ui.muted}>{t("promptsEmpty")}</p>
        ) : (
          TOPICS.filter((topic) => byTopic(topic).length > 0).map((topic) => (
            <div key={topic} className="flex flex-col gap-2">
              <h3 className="text-sm font-semibold tracking-wide text-fg-2 uppercase">{t(`topics.${topic}`)}</h3>
              <ul className="grid gap-2">
                {byTopic(topic).map((q: Prompt) => (
                  <li key={q.id} className={`${ui.card} flex items-start justify-between gap-4`}>
                    <div className="flex flex-col gap-1">
                      <span>{q.text}</span>
                      <span className={ui.muted}>{tLang((q.locale ?? "en") as Lang)}</span>
                    </div>
                    <form action={deletePrompt.bind(null, locale, id, q.id!)}>
                      <button
                        type="submit"
                        aria-label={t("promptDeleteLabel", { text: q.text ?? "" })}
                        className="text-sm text-fg-2 underline underline-offset-4 hover:text-bad"
                      >
                        {t("promptDelete")}
                      </button>
                    </form>
                  </li>
                ))}
              </ul>
            </div>
          ))
        )}
      </section>
    </ProjectShell>
  );
}
