import { getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge, Tag } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import {
  copyText,
  failureKey,
  groupSources,
  isArtifactType,
  prettyJsonLd,
  shown,
  type ArtifactSource,
  type Brief,
  type Faq,
  type Schema,
} from "@/lib/artifacts";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { requireSession } from "@/lib/session";

import { editArtifact, regenerateArtifact } from "../../actions";
import { BackLink, ProjectFrame } from "../../project-frame";
import { AutoRefresh } from "../../scan-controls";
import { ArtifactStatus } from "../status";
import { ArtifactTools } from "./tools";

export default function ArtifactPage({ params }: PageProps<"/[locale]/projects/[id]/artifacts/[artifactId]">) {
  return (
    <Suspense fallback={<Loading />}>
      <Artifact params={params} />
    </Suspense>
  );
}

async function Loading() {
  const t = await getTranslations("Project");
  return <p role="status">{t("loading")}</p>;
}

/** One artifact (artifacts REQ-15, REQ-16, REQ-22): progress while written, the content, edit, copy, regenerate, sources. */
async function Artifact({ params }: { params: Promise<{ id: string; artifactId: string }> }) {
  const { id, artifactId } = await params;
  const locale = await currentLocale();
  const session = await requireSession(locale, `/projects/${id}/artifacts/${artifactId}`);
  const [t, tProject] = await Promise.all([getTranslations("Artifacts"), getTranslations("Project")]);
  const core = await coreFor(session);
  const [project, scans, artifact] = await Promise.all([
    core.GET("/v1/projects/{id}", { params: { path: { id } } }),
    core.GET("/v1/projects/{projectId}/scans", { params: { path: { projectId: id } } }),
    core.GET("/v1/projects/{projectId}/artifacts/{artifactId}", { params: { path: { projectId: id, artifactId } } }),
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
  const d = artifact.data;
  const s = d?.summary;
  if (!d || !s || !isArtifactType(s.type)) {
    return (
      <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="recommendations">
        <p role={artifact.response.status === 404 ? undefined : "alert"} className={artifact.response.status === 404 ? ui.muted : ui.error}>
          {t(artifact.response.status === 404 ? "notFound" : "loadError")}
        </p>
      </ProjectFrame>
    );
  }
  const type = s.type;
  const content = shown(d);
  const sources = groupSources(d.sources ?? []);
  const refs = new Map(sources.map((x, i) => [x.id ?? "", i + 1]));
  const back = (
    <Link href={`/projects/${id}/recommendations/${s.recommendationId}`} className={`${ui.link} text-sm`}>
      {t("back")}
    </Link>
  );
  const labels = { audience: t("brief.audience"), intent: t("brief.intent"), messages: t("brief.messages"), facts: t("brief.facts"), earn: t("brief.earn") };

  return (
    <ProjectFrame locale={locale} project={project.data} scans={scans.data} current="recommendations">
      {back}
      <header className="flex flex-col gap-2">
        <h1 className={`${ui.h1} flex items-center gap-2`}>
          <Icon name="artifacts" className="size-6 text-you" />
          {t(`type.${type}`)}
        </h1>
        <div className="flex flex-wrap items-center gap-2">
          <Tag>{(s.locale ?? "").toUpperCase()}</Tag>
          <Tag>{t("version", { version: s.version ?? 1 })}</Tag>
          <ArtifactStatus status={s.status} edited={s.edited} />
        </div>
        <AutoRefresh active={s.status === "generating"} />
        <div aria-live="polite">
          {s.status === "generating" && (
            <p role="status" className={`${ui.card} mt-2 flex items-center gap-2 text-sm text-fg-2`}>
              <span aria-hidden="true" className="size-2 animate-pulse rounded-full bg-warn" />
              {t("writing")}
            </p>
          )}
        </div>
      </header>

      {s.status === "failed" && (
        <section className={`${ui.card} flex flex-col gap-3 border-l-4 border-l-bad`}>
          <p role="alert" className="text-sm text-fg">
            {t(`failure.${failureKey(s.reason)}`)}
          </p>
          <p className={ui.muted}>{t("notCounted")}</p>
          <ArtifactTools type={type} copy="" edited={false} editValue="" faq={[]} ready={false}
            regenerate={regenerateArtifact.bind(null, locale, id, artifactId)} edit={editArtifact.bind(null, locale, id, artifactId)} />
        </section>
      )}

      {s.status === "ready" && content && (
        <>
          <section aria-labelledby="artifact-content" className={`${ui.card} flex flex-col gap-4`}>
            <h2 id="artifact-content" className="sr-only">
              {t(`type.${type}`)}
            </h2>
            {type === "brief" && <BriefView b={content as Brief} refs={refs} labels={labels} />}
            {type === "faq" && <FaqView f={content as Faq} refs={refs} />}
            {type === "schema" && (
              <pre className="overflow-x-auto rounded-sm bg-panel-2 p-3 font-data text-xs text-fg">{prettyJsonLd((content as Schema).jsonld)}</pre>
            )}
          </section>
          <ArtifactTools
            type={type}
            copy={copyText(type, content, labels)}
            edited={s.edited ?? false}
            editValue={type === "schema" ? prettyJsonLd((content as Schema).jsonld) : JSON.stringify(content, null, 2)}
            faq={type === "faq" ? ((content as Faq).items ?? []).map((i) => ({ question: i.question ?? "", answer: i.answer ?? "", sources: i.sources ?? [] })) : []}
            ready
            regenerate={regenerateArtifact.bind(null, locale, id, artifactId)}
            edit={editArtifact.bind(null, locale, id, artifactId)}
            schemaSources={type === "schema" ? ((content as Schema).sources ?? []) : undefined}
          />
        </>
      )}

      {sources.length > 0 && (
        <section aria-labelledby="artifact-sources" className={`${ui.card} flex flex-col gap-3`}>
          <h2 id="artifact-sources" className={ui.h2}>
            {t("sources")}
          </h2>
          <ol className="flex flex-col gap-2">
            {sources.map((x, i) => (
              <SourceRow key={x.id} n={i + 1} source={x} label={t(`sourceKind.${x.kind ?? "answer"}`)} />
            ))}
          </ol>
        </section>
      )}
    </ProjectFrame>
  );
}

function Refs({ ids, refs }: { ids?: string[]; refs: Map<string, number> }) {
  const ns = (ids ?? []).map((i) => refs.get(i)).filter((n): n is number => n !== undefined);
  if (ns.length === 0) return null;
  return <sup className="ml-1 font-data text-[0.65rem] text-fg-3">{ns.map((n) => `[${n}]`).join("")}</sup>;
}

function BriefView({ b, refs, labels }: { b: Brief; refs: Map<string, number>; labels: Record<string, string> }) {
  return (
    <div className="flex flex-col gap-3 text-sm text-fg-2">
      <h3 className="font-display text-lg font-bold text-fg">{b.title}</h3>
      <dl className="grid gap-1 sm:grid-cols-[auto_1fr] sm:gap-x-4">
        <dt className="text-fg-3">{labels.audience}</dt>
        <dd>{b.audience}</dd>
        <dt className="text-fg-3">{labels.intent}</dt>
        <dd>{b.searchIntent}</dd>
      </dl>
      <h4 className="font-semibold text-fg">{labels.messages}</h4>
      <ul className="list-disc pl-5">
        {(b.keyMessages ?? []).map((m, i) => (
          <li key={i}>
            {m.text}
            <Refs ids={m.sources} refs={refs} />
          </li>
        ))}
      </ul>
      {(b.outline ?? []).map((sec, i) => (
        <div key={i} className="flex flex-col gap-1">
          <h4 className="font-semibold text-fg">{sec.heading}</h4>
          <ul className="list-disc pl-5">
            {(sec.points ?? []).map((p, j) => (
              <li key={j}>
                {p.text}
                <Refs ids={p.sources} refs={refs} />
              </li>
            ))}
          </ul>
        </div>
      ))}
      {(b.facts ?? []).length > 0 && (
        <>
          <h4 className="font-semibold text-fg">{labels.facts}</h4>
          <ul className="list-disc pl-5">
            {(b.facts ?? []).map((f, i) => (
              <li key={i}>
                {f.text}
                <Refs ids={f.sources} refs={refs} />
              </li>
            ))}
          </ul>
        </>
      )}
      {(b.sourcesToEarn ?? []).length > 0 && (
        <>
          <h4 className="font-semibold text-fg">{labels.earn}</h4>
          <ul className="flex flex-col gap-1">
            {(b.sourcesToEarn ?? []).map((e, i) => (
              <li key={i}>
                <a href={e.url} rel="noopener noreferrer nofollow" target="_blank" className={`${ui.link} font-data text-xs text-you`}>
                  {e.url}
                </a>{" "}
                {e.why}
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}

function FaqView({ f, refs }: { f: Faq; refs: Map<string, number> }) {
  return (
    <dl className="flex flex-col gap-3">
      {(f.items ?? []).map((item, i) => (
        <div key={i} className="flex flex-col gap-1">
          <dt className="text-sm font-semibold text-fg">{item.question}</dt>
          <dd className="text-sm text-fg-2">
            {item.answer}
            <Refs ids={item.sources} refs={refs} />
          </dd>
        </div>
      ))}
    </dl>
  );
}

function SourceRow({ n, source, label }: { n: number; source: ArtifactSource; label: string }) {
  const tone = source.kind === "own" ? "good" : source.kind === "cited" ? "neutral" : "you";
  const icon = source.kind === "own" ? "domains" : source.kind === "cited" ? "arrow" : "answers";
  return (
    <li className="flex flex-col gap-1 border-t border-line pt-2 first:border-t-0 first:pt-0">
      <span className="flex flex-wrap items-center gap-2">
        <span className="font-data text-xs text-fg-3">[{n}]</span>
        <Badge tone={tone} icon={icon}>
          {label}
        </Badge>
        {source.url && (
          <a href={source.url} rel="noopener noreferrer nofollow" target="_blank" className={`${ui.link} min-w-0 truncate font-data text-xs text-you`}>
            {source.url}
          </a>
        )}
      </span>
      {source.excerpt && <p className="line-clamp-2 text-xs text-fg-3">{source.excerpt}</p>}
    </li>
  );
}
