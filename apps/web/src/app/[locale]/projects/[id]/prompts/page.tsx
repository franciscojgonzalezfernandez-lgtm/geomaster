import type { components } from "@geomaster/api-contract";
import { getPlan, type PlanId } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge, STRIPE, Tag, type Tone } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { Count } from "@/components/ui/meter";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref } from "@/lib/answers";
import { coreFor } from "@/lib/core";
import { parseFilters, scoreQuery } from "@/lib/filters";
import { currentLocale } from "@/lib/locale";
import { packView } from "@/lib/prompt-pack";
import { isActiveScan, retryHintKey, TOPICS, type Topic } from "@/lib/scan-errors";
import { requireSession } from "@/lib/session";

import { addPrompt, deletePrompt, retryScan, setKeyPrompt, startPromptPack, startScan } from "../actions";
import { FilterBar } from "../filter-bar";
import { BackLink, ProjectFrame } from "../project-frame";
import { PromptForm } from "../prompt-form";
import { PromptPack } from "../prompt-pack";
import { RetryButton, ScanButton } from "../scan-controls";

import { KeyToggle } from "./key-toggle";
import { PromptResults } from "./prompt-results";

type Scan = components["schemas"]["ScanView"];
type Prompt = components["schemas"]["PromptResponse"];
type Lang = "en" | "de" | "fr" | "es";
type Engine = "openai" | "gemini" | "claude";
type ScanStatus = "queued" | "running" | "completed" | "partial" | "failed";

/** How a scan went, as the colour of its card edge and status badge. */
function scanTone(s: Scan): Tone {
  if (s.status === "failed") return "bad";
  if (s.status === "partial" || (s.unitsFailed ?? 0) > 0) return "warn";
  if (s.status === "completed") return "good";
  return "you";
}

const muted = ui.muted;
const card = ui.card;

export default function PromptsPage({ params, searchParams }: PageProps<"/[locale]/projects/[id]/prompts">) {
  return (
    <Suspense fallback={<ProjectLoading />}>
      <PromptsDetail params={params} searchParams={searchParams} />
    </Suspense>
  );
}

async function ProjectLoading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** Prompts view: prompts (scan-engine REQ-1, REQ-2), the first "Scan now" (REQ-16; later ones are in the header) and scans per engine (REQ-17). */
async function PromptsDetail({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const [{ id }, query] = await Promise.all([params, searchParams]);
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/prompts`);
  const [t, tLang, tEngine, format] = await Promise.all([
    getTranslations("Project"),
    getTranslations("Languages"),
    getTranslations("Engines"),
    getFormatter(),
  ]);
  const core = await coreFor(session);
  const path = { params: { path: { projectId: id } } };
  const [project, prompts, scans, account, pack] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/prompts", path),
    core.GET("/v1/projects/{projectId}/scans", path),
    core.GET("/v1/account"),
    core.GET("/v1/projects/{projectId}/prompt-pack", path),
  ]);

  if (project.response.status === 404) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className={ui.h1}>{t("notFound")}</h1>
        <BackLink label={t("back")} />
      </div>
    );
  }
  if (!project.data || !prompts.data || !scans.data) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }

  const p = project.data;
  const languages = (p.languages ?? []) as Lang[];
  const plan = getPlan((account.data?.planId ?? "free") as PlanId);
  const promptCap = plan.prompts;
  const keyPrompts = prompts.data.filter((q) => q.key);
  const keyAllowed = plan.keyPrompts !== 0;
  const byTopic = (topic: Topic) => prompts.data!.filter((q) => q.topic === topic);
  const filters = parseFilters(query, languages);

  return (
    <ProjectFrame locale={locale} project={p} scans={scans.data} current="prompts">
      <FilterBar
        filters={filters}
        languages={languages.map((l) => ({ value: l, label: tLang(l) }))}
        engineNames={{ openai: tEngine("openai"), gemini: tEngine("gemini"), claude: tEngine("claude") }}
        showPeriod={false}
      />
      <Suspense key={JSON.stringify(filters)} fallback={<p role="status" className={`${ui.card} ${muted}`}>{t("loading")}</p>}>
        <PromptResults core={core} projectId={id} base={`/projects/${id}`} scope={scoreQuery(filters)} keyPrompts={keyPrompts.map((q) => q.id!)} />
      </Suspense>
      <section aria-labelledby="scans-heading" className="flex flex-col gap-4">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <h2 id="scans-heading" className={`${ui.h2} scroll-mt-24`}>
            {t("scansTitle")}
          </h2>
          {scans.data.length === 0 && <ScanButton action={startScan.bind(null, locale, id)} active={false} firstScan />}
        </div>
        {scans.data.length === 0 ? (
          <p className={muted}>{t("scansEmpty")}</p>
        ) : (
          <ul className="grid gap-3">
            {scans.data.map((s: Scan) => (
              <li key={s.id} className={`${card} ${STRIPE[scanTone(s)]}`}>
                <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
                  <time dateTime={s.createdAt} className="font-data text-sm font-medium">
                    {s.createdAt ? format.dateTime(new Date(s.createdAt), { dateStyle: "medium", timeStyle: "short" }) : null}
                  </time>
                  <Badge tone={scanTone(s)} icon={s.status === "completed" ? "check" : undefined}>
                    {t(`scanStatus.${(s.status ?? "queued") as ScanStatus}`)}
                  </Badge>
                  {s.scope === "key" && <span className={ui.chip}>{t("keyRun")}</span>}
                  <Count
                    icon={<Icon name="answers" className="size-3.5" />}
                    value={`${s.unitsDone ?? 0} / ${s.unitsTotal ?? 0}`}
                    text={t("scanProgress", { done: s.unitsDone ?? 0, total: s.unitsTotal ?? 0, failed: 0 })}
                  />
                  {(s.unitsFailed ?? 0) > 0 && <Badge tone="warn">{t("scanFailed", { failed: s.unitsFailed ?? 0 })}</Badge>}
                  {s.costChf != null && (
                    <Count
                      icon={<Icon name="card" className="size-3.5" />}
                      value={format.number(s.costChf, { style: "currency", currency: "CHF", maximumFractionDigits: 2 })}
                      text={t("scanCost", { amount: format.number(s.costChf, { style: "currency", currency: "CHF", maximumFractionDigits: 2 }) })}
                    />
                  )}
                  {!isActiveScan(s.status) && (s.unitsDone ?? 0) > 0 && s.id && (
                    <Link href={answersHref(`/projects/${id}`, { scanId: s.id })} className={`inline-flex items-center gap-1 text-sm text-fg-2 sm:ml-auto ${ui.link}`}>
                      {t("scanAnswers")}
                      <Icon name="arrow" className="size-3.5" />
                    </Link>
                  )}
                </div>
                {!isActiveScan(s.status) && (s.unitsFailed ?? 0) > 0 && s.id && (
                  <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                    <p className={`text-sm ${muted}`}>
                      {t(retryHintKey(s.retry), {
                        count: s.unitsFailed ?? 0,
                        engine: format.list(
                          (s.engines ?? []).filter((e) => (e.failed ?? 0) > 0).map((e) => tEngine((e.engine ?? "openai") as Engine)),
                          { type: "conjunction" },
                        ),
                      })}
                    </p>
                    <RetryButton action={retryScan.bind(null, locale, s.id)} />
                  </div>
                )}
                <ul className="mt-3 grid gap-x-4 gap-y-2 sm:grid-cols-3">
                  {(s.engines ?? []).map((e) => {
                    const total = e.total ?? 0;
                    const finished = (e.done ?? 0) + (e.failed ?? 0);
                    const engine = tEngine((e.engine ?? "openai") as Engine);
                    return (
                      <li key={e.engine} className="grid gap-1 text-sm">
                        <div className="flex items-baseline justify-between gap-2">
                          <span className="font-semibold">{engine}</span>
                          <span className={`font-data text-xs ${(e.failed ?? 0) > 0 ? "text-warn" : "text-fg-3"}`}>
                            {t("engineProgress", { done: e.done ?? 0, total, failed: e.failed ?? 0 })}
                          </span>
                        </div>
                        <progress
                          value={finished}
                          max={Math.max(total, 1)}
                          aria-label={t("engineProgressLabel", { engine })}
                          className="h-1.5 w-full accent-you"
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

      <section aria-labelledby="prompts-heading" className="flex flex-col gap-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 id="prompts-heading" className={`${ui.h2} scroll-mt-24`}>
            {t("promptsTitle")}
          </h2>
          {promptCap !== null && <p className={muted}>{t("promptsUsage", { used: prompts.data.length, allowed: promptCap })}</p>}
        </div>
        {keyAllowed && (
          <p className={muted}>
            {plan.keyPrompts === null ? t("keyHintUnlimited") : t("keyHint", { allowed: plan.keyPrompts })} {t("keyMarked", { count: keyPrompts.length })}
          </p>
        )}
        <PromptPack view={packView(pack.data?.pack)} start={startPromptPack.bind(null, locale, id)} />
        <PromptForm
          action={addPrompt.bind(null, locale, id)}
          languages={languages.map((l) => ({ code: l, name: tLang(l) }))}
          defaultLanguage={languages.includes(locale) ? locale : (languages[0] ?? locale)}
        />
        {prompts.data.length === 0 ? (
          <p className={muted}>{t("promptsEmpty")}</p>
        ) : (
          TOPICS.filter((topic) => byTopic(topic).length > 0).map((topic) => (
            <div key={topic} className="flex flex-col gap-2">
              <h3 className="flex items-baseline gap-2 text-sm font-semibold tracking-wide text-fg-2 uppercase">
                {t(`topics.${topic}`)}
                <span className="font-data text-xs font-normal text-fg-3">{byTopic(topic).length}</span>
              </h3>
              <ul className="grid gap-2">
                {byTopic(topic).map((q: Prompt) => (
                  <li key={q.id} className={`${card} flex flex-wrap items-center gap-3 py-2.5`}>
                    <Tag title={tLang((q.locale ?? "en") as Lang)}>{(q.locale ?? "en").toUpperCase()}</Tag>
                    <span className="min-w-0 flex-1">{q.text}</span>
                    {(keyAllowed || q.key) && (
                      <KeyToggle action={setKeyPrompt.bind(null, locale, id, q.id!, !q.key)} isKey={q.key ?? false} text={q.text ?? ""} />
                    )}
                    <form action={deletePrompt.bind(null, locale, id, q.id!)}>
                      <button
                        type="submit"
                        aria-label={t("promptDeleteLabel", { text: q.text ?? "" })}
                        title={t("promptDeleteLabel", { text: q.text ?? "" })}
                        className="grid size-8 place-items-center rounded-sm text-fg-3 hover:bg-bad/10 hover:text-bad"
                      >
                        <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" className="size-4">
                          <path d="M4.5 7h15M10 11v6M14 11v6M6.5 7l1 12.5h9l1-12.5M9.5 7V4.5h5V7" />
                        </svg>
                      </button>
                    </form>
                  </li>
                ))}
              </ul>
            </div>
          ))
        )}
      </section>
    </ProjectFrame>
  );
}
