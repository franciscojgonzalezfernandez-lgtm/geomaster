import { getTranslations } from "next-intl/server";
import { Suspense, type ReactNode } from "react";

import type { Metadata } from "next";

import { SiteFooter } from "@/components/site-footer";
import { SiteHeader } from "@/components/site-header";
import { AnswerText } from "@/components/ui/answer-text";
import { SearchSuggestions } from "@/components/ui/search-suggestions";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import type { AppLocale } from "@/i18n/routing";
import { highlight } from "@/lib/answers";
import { loadCheck, type FreeCheck } from "@/lib/free-tool/check";
import { CHECK_ENGINES } from "@/lib/free-tool/engines";
import { failureKind, progress, sources, verdict, type StepState } from "@/lib/free-tool/result";
import { currentLocale } from "@/lib/locale";
import { openGraphBase } from "@/lib/seo";

import { AutoRefresh } from "./auto-refresh";
import { CopyLink } from "./copy-link";

const engineOf = (check: FreeCheck) => CHECK_ENGINES.find((e) => e.id === check.engine) ?? CHECK_ENGINES[0];

/** Shareable but never indexed (REQ-14): the page is about somebody's business. */
export async function generateMetadata({ params }: PageProps<"/[locale]/check/result/[id]">): Promise<Metadata> {
  const [{ id }, locale, t] = await Promise.all([params, currentLocale(), getTranslations("FreeTool.result")]);
  const check = await loadCheck(id);
  const robots = { index: false, follow: true };
  if (typeof check === "string") return { title: t("missingTitle"), robots };
  const title = t("title", { engine: engineOf(check).name, domain: check.domain ?? "" });
  return { title, robots, openGraph: { ...openGraphBase(locale), type: "website", title, url: `/${locale}/check/result/${id}` } };
}

/** The result of an anonymous check (specs/free-tool T6, REQ-6..REQ-8, REQ-14). */
export default function CheckResultPage({ params }: PageProps<"/[locale]/check/result/[id]">) {
  return (
    <>
      <SiteHeader />
      <main id="main" className={`flex-1 ${ui.paper}`}>
        <div className="mx-auto flex max-w-4xl flex-col gap-10 px-4 py-12 sm:px-6">
          <Suspense fallback={<div className="min-h-96" />}>
            <Result params={params} />
          </Suspense>
        </div>
      </main>
      <SiteFooter />
    </>
  );
}

async function Result({ params }: { params: Promise<{ id: string }> }) {
  const [{ id }, locale, t] = await Promise.all([params, currentLocale(), getTranslations("FreeTool.result")]);
  const check = await loadCheck(id);
  if (check === "error") {
    return (
      <Notice title={t("failedTitle")} body={t("loadError")} />
    );
  }
  if (check === "missing") {
    return (
      <Notice title={t("missingTitle")} body={t("missingBody")}>
        <Link href={`/check/${CHECK_ENGINES[0].slug}`} className={`${ui.buttonPrimary} self-start`}>
          {t("retry")}
        </Link>
      </Notice>
    );
  }
  const engine = engineOf(check);
  if (check.status === "failed") {
    return (
      <Notice title={t("failedTitle")} body={t(`failed.${failureKind(check.failReason)}`, { engine: engine.name, domain: check.domain ?? "" })}>
        <Link href={`/check/${engine.slug}`} className={`${ui.buttonPrimary} self-start`}>
          {t("retry")}
        </Link>
      </Notice>
    );
  }
  return check.status === "done" ? <Finished check={check} locale={locale} /> : <Running check={check} />;
}

function Notice({ title, body, children }: { title: string; body: string; children?: ReactNode }) {
  return (
    <section className="flex flex-col gap-5">
      <h1 className="font-display text-4xl font-bold text-balance sm:text-5xl">{title}</h1>
      <p className="max-w-[60ch] text-lg text-fg-2">{body}</p>
      {children}
    </section>
  );
}

const STEP_MARK: Record<StepState, string> = {
  done: "bg-you",
  now: "border-2 border-you motion-safe:animate-pulse",
  next: "border border-line-2",
};

async function Running({ check }: { check: FreeCheck }) {
  const t = await getTranslations("FreeTool.result");
  const args = { engine: engineOf(check).name, domain: check.domain ?? "" };
  const labels = { done: t("stepDone"), now: t("stepNow"), next: t("stepNext") };
  return (
    <section aria-labelledby="running-title" className="flex flex-col gap-6">
      <AutoRefresh />
      <h1 id="running-title" className="font-display text-4xl font-bold text-balance sm:text-5xl">
        {t("runningTitle", args)}
      </h1>
      <p className="max-w-[60ch] text-lg text-fg-2">{t("runningNote")}</p>
      <ol aria-live="polite" className={`${ui.card} flex flex-col gap-4 p-5 sm:p-6`}>
        {progress(check).map(({ step, state }) => (
          <li key={step} className={`flex items-center gap-3 ${state === "next" ? "text-fg-3" : "text-fg"}`}>
            <span aria-hidden="true" className={`size-3.5 shrink-0 rounded-full ${STEP_MARK[state]}`} />
            <span className="min-w-0 break-words">{t(`progress.${step}`, args)}</span>
            <span className="ml-auto font-data text-xs text-fg-3">{labels[state]}</span>
          </li>
        ))}
      </ol>
      {check.question && (
        <div className="flex flex-col gap-1">
          <h2 className="text-sm text-fg-3">{t("question")}</h2>
          <p lang={check.locale} className="text-xl font-semibold">
            {check.question}
          </p>
        </div>
      )}
    </section>
  );
}

async function Finished({ check, locale }: { check: FreeCheck; locale: AppLocale }) {
  const [t, tTool] = await Promise.all([getTranslations("FreeTool.result"), getTranslations("FreeTool")]);
  const engine = engineOf(check);
  const { brand, position, total } = verdict(check);
  const brands = check.brands ?? [];
  const cited = sources(check);
  const segments = highlight(
    check.answer?.text ?? "",
    brands.map((b) => ({ name: b.name, kind: b.own ? "own" : "competitor" })),
  );
  const context = t("context", {
    language: new Intl.DisplayNames([locale], { type: "language" }).of(check.locale ?? locale) ?? "",
    country: new Intl.DisplayNames([locale], { type: "region" }).of(check.country ?? "CH") ?? "",
    date: new Intl.DateTimeFormat(locale, { dateStyle: "long", timeZone: "Europe/Zurich" }).format(new Date(check.createdAt ?? 0)),
  });

  return (
    <>
      <header className="flex flex-col gap-4">
        <p className="font-data text-sm break-all text-fg-2">{check.domain}</p>
        <h1 className="font-display text-4xl leading-none font-bold text-balance break-words uppercase sm:text-6xl">
          {t(position === null ? "notNamed" : "named", { engine: engine.name, brand })}
        </h1>
        <p className="text-xl text-fg-2">{position === null ? t("others", { count: total }) : t("position", { position, total })}</p>
      </header>

      <section aria-labelledby="result-question" className="flex flex-col gap-1.5">
        <h2 id="result-question" className="text-sm text-fg-3">
          {t("question")}
        </h2>
        <p lang={check.locale} className="text-xl font-semibold text-balance">
          {check.question}
        </p>
        <p className="text-sm text-fg-3">{context}</p>
      </section>

      <section aria-labelledby="result-answer" className={`${ui.card} flex flex-col gap-5 p-5 sm:p-7`}>
        <h2 id="result-answer" className="flex items-center gap-3 font-display text-2xl font-bold">
          {t("answer")}
          <span className="rounded-full bg-you px-2.5 py-0.5 font-data text-xs font-semibold text-you-ink">{engine.name}</span>
        </h2>
        <AnswerText segments={segments} kindLabel={(kind) => t(kind === "own" ? "own" : "other")} lang={check.locale} className="text-base" />
        <SearchSuggestions html={check.answer?.searchSuggestionsHtml} />
      </section>

      <div className="grid gap-10 sm:grid-cols-2">
        {brands.length > 0 && (
          <section aria-labelledby="result-brands" className="flex min-w-0 flex-col gap-3">
            <h2 id="result-brands" className={ui.h2}>
              {t("brands")}
            </h2>
            <ol className="flex flex-col divide-y divide-line-2 border-y border-line-2">
              {brands.map((b) => (
                <li key={`${b.position}-${b.name}`} className="flex items-baseline gap-3 py-2">
                  <span className="w-6 font-data text-sm text-fg-3">{b.position}</span>
                  <span className={`min-w-0 break-words ${b.own ? "font-semibold text-you" : ""}`}>{b.name}</span>
                  {b.own && <span className="ml-auto font-data text-xs text-you">{t("own")}</span>}
                </li>
              ))}
            </ol>
          </section>
        )}
        <section aria-labelledby="result-sources" className="flex min-w-0 flex-col gap-3">
          <h2 id="result-sources" className={ui.h2}>
            {t("sources")}
          </h2>
          {cited.length === 0 ? (
            <p className="text-fg-2">{t("noSources")}</p>
          ) : (
            <ul className="flex flex-col divide-y divide-line-2 border-y border-line-2">
              {cited.map((s) => (
                <li key={s.url} className="py-2">
                  <a href={s.url} rel="noopener nofollow" target="_blank" className={`block break-words ${ui.link}`}>
                    {s.label}
                  </a>
                  {s.domain && s.domain !== s.label && <span className="font-data text-xs text-fg-3">{s.domain}</span>}
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      {/* REQ-7: never a result without saying what one answer is worth. */}
      <section aria-labelledby="result-sample" className="flex flex-col gap-3 rounded-md border border-you/40 bg-panel p-6 sm:p-8">
        <h2 id="result-sample" className="font-display text-2xl font-bold text-balance">
          {tTool("sampleTitle")}
        </h2>
        <p className="max-w-[65ch] text-fg-2">{tTool("sampleBody")}</p>
        <Link href="/signin" className={`${ui.buttonPrimary} self-start`}>
          {tTool("sampleCta")}
        </Link>
      </section>

      <div className="flex flex-wrap items-end justify-between gap-6">
        <nav aria-labelledby="result-again" className="flex flex-col gap-3">
          <h2 id="result-again" className={ui.h2}>
            {t("again")}
          </h2>
          <ul className="flex flex-wrap gap-2">
            {CHECK_ENGINES.filter((e) => e.id !== engine.id).map((e) => (
              <li key={e.slug}>
                <Link href={`/check/${e.slug}`} className={`${ui.chip} inline-block py-1.5 hover:border-you hover:text-fg`}>
                  {e.name}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
        <CopyLink label={t("copy")} done={t("copied")} />
      </div>
    </>
  );
}
