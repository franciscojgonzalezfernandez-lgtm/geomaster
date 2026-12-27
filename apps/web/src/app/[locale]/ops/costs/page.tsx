import type { components } from "@geomaster/api-contract";
import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { getFormatter, getTranslations } from "next-intl/server";
import { Suspense } from "react";

import { Badge } from "@/components/ui/badge";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { coreFor } from "@/lib/core";
import { currentLocale } from "@/lib/locale";
import { adjacentMonths, isOpsEmail, opsMonth } from "@/lib/ops";
import { requireSession } from "@/lib/session";

type OpsCosts = components["schemas"]["OpsCosts"];
type Line = components["schemas"]["OpsCostLine"];
type SearchParams = Promise<{ month?: string | string[] }>;

const PROVIDERS = ["openai", "gemini", "claude", "other"] as const;
const PURPOSES = ["scan_answers", "extraction", "onboarding", "recommendations", "embeddings", "artifacts", "free_tool"] as const;

function isOneOf<K extends string>(list: readonly K[], key: string): key is K {
  return (list as readonly string[]).includes(key);
}

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("Ops");
  return { title: t("title") };
}

/** Operator backoffice: the month's costs (specs/budget-guard-backoffice T3, REQ-12, REQ-13). */
export default async function OpsCostsPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("Ops");
  return (
    <div className="mx-auto flex w-full max-w-5xl flex-col gap-6">
      <Suspense fallback={<p role="status">{t("loading")}</p>}>
        <CostsPanel searchParams={searchParams} />
      </Suspense>
    </div>
  );
}

async function CostsPanel({ searchParams }: { searchParams: SearchParams }) {
  const locale = await currentLocale();
  const session = await requireSession(locale, "/ops/costs");
  if (!isOpsEmail(session.user.email)) notFound();

  const [t, format, params] = await Promise.all([getTranslations("Ops"), getFormatter(), searchParams]);
  const core = await coreFor(session, { ops: true });
  const month = opsMonth(params.month);
  const { data } = await core.GET("/v1/ops/costs", { params: { query: month ? { month } : {} } });
  if (!data) {
    return (
      <>
        <h1 className={ui.h1}>{t("title")}</h1>
        <p role="alert" className={ui.error}>
          {t("loadError")}
        </p>
      </>
    );
  }

  const chf = (value: number | undefined | null, digits = 2) =>
    value === undefined || value === null
      ? t("noValue")
      : format.number(value, { style: "currency", currency: "CHF", minimumFractionDigits: digits, maximumFractionDigits: digits });
  const count = (value: number) => format.number(value);
  const provider = (key: string) => (isOneOf(PROVIDERS, key) ? t(`providers.${key}`) : key);
  const purpose = (key: string) => (isOneOf(PURPOSES, key) ? t(`purposes.${key}`) : key);
  const shown = data.month ?? month ?? new Date().toISOString().slice(0, 7);
  const { previous, next } = adjacentMonths(shown);
  const monthTitle = format.dateTime(new Date(`${shown}-01T00:00:00Z`), { month: "long", year: "numeric", timeZone: "UTC" });
  const f = data.forecast ?? {};
  const level = f.level ?? "NORMAL";
  const levelTone = level === "NORMAL" ? "good" : level === "FREE_TOOL_PAUSED" ? "warn" : "bad";

  return (
    <>
      <header className="flex flex-col gap-2">
        <h1 className={ui.h1}>
          {t("title")} · {monthTitle}
        </h1>
        <p className={ui.muted}>{t("intro")}</p>
        <nav aria-label={t("monthNav")} className="flex gap-4 text-sm">
          <Link className={ui.link} href={{ pathname: "/ops/costs", query: { month: previous } }}>
            {t("previous")}
          </Link>
          <Link className={ui.link} href={{ pathname: "/ops/costs", query: { month: next } }}>
            {t("next")}
          </Link>
        </nav>
      </header>

      <dl className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Figure term={t("spend")} value={chf(data.spendChf)} />
        <Figure term={t("forecastLoss")} value={chf(f.forecastLossChf)} note={t("limit", { limit: chf(f.limitChf, 0) })} />
        <Figure
          term={t("costPerAnswer")}
          value={chf(data.costPerAnswerChf, 4)}
          note={t("target", { target: chf(data.targetCostPerAnswerChf) })}
          badge={
            data.costPerAnswerChf == null ? undefined : (
              <Badge tone={data.aboveTarget ? "bad" : "good"} icon={data.aboveTarget ? undefined : "check"}>
                {data.aboveTarget ? t("aboveTarget") : t("onTarget")}
              </Badge>
            )
          }
        />
        <Figure term={t("answers")} value={count(data.answers ?? 0)} />
      </dl>

      <section aria-labelledby="ops-forecast" className={`${ui.card} flex flex-col gap-3`}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="ops-forecast" className="font-semibold">
            {t("level")}
          </h2>
          <Badge tone={levelTone} icon={level === "NORMAL" ? "check" : undefined}>
            {t(`levels.${level}`)}
          </Badge>
        </div>
        <dl className="grid gap-2 text-sm sm:grid-cols-3">
          <Pair term={t("forecastSpend")} value={chf(f.forecastSpendChf)} />
          <Pair term={t("fixedCosts")} value={chf(f.fixedCostsChf)} />
          <Pair term={t("revenue")} value={chf(f.revenueChf)} />
        </dl>
      </section>

      <div className="grid gap-4 md:grid-cols-2">
        <LineTable title={t("byProvider")} lines={data.byProvider ?? []} name={provider} t={t} chf={chf} count={count} />
        <LineTable title={t("byPurpose")} lines={data.byPurpose ?? []} name={purpose} t={t} chf={chf} count={count} />
      </div>

      <Spenders data={data} t={t} chf={chf} count={count} />
    </>
  );
}

type T = Awaited<ReturnType<typeof getTranslations<"Ops">>>;
type Chf = (value: number | undefined | null, digits?: number) => string;

function Figure({ term, value, note, badge }: { term: string; value: string; note?: string; badge?: React.ReactNode }) {
  return (
    <div className={`${ui.card} flex flex-col gap-1`}>
      <dt className="text-sm text-fg-2">{term}</dt>
      <dd className="font-data text-2xl font-bold">{value}</dd>
      {note && <dd className="text-xs text-fg-3">{note}</dd>}
      {badge && <dd>{badge}</dd>}
    </div>
  );
}

function Pair({ term, value }: { term: string; value: string }) {
  return (
    <div className="flex flex-col">
      <dt className="text-fg-2">{term}</dt>
      <dd className="font-data">{value}</dd>
    </div>
  );
}

const th = "py-1 pr-3 font-normal";
const td = "py-1.5 pr-3 font-data";

function LineTable(props: { title: string; lines: Line[]; name: (key: string) => string; t: T; chf: Chf; count: (n: number) => string }) {
  const { title, lines, name, t, chf, count } = props;
  return (
    <section className={`${ui.card} overflow-x-auto`}>
      <table className="w-full text-left text-sm">
        <caption className="mb-2 text-left font-semibold">{title}</caption>
        <thead className="text-xs text-fg-3">
          <tr>
            <th scope="col" className={th}>{t("key")}</th>
            <th scope="col" className={`${th} text-right`}>{t("calls")}</th>
            <th scope="col" className={`${th} text-right`}>{t("cost")}</th>
          </tr>
        </thead>
        <tbody>
          {lines.length === 0 ? (
            <tr>
              <td colSpan={3} className="py-1.5 text-fg-3">{t("none")}</td>
            </tr>
          ) : (
            lines.map((l) => (
              <tr key={l.key} className="border-t border-line">
                <th scope="row" className="py-1.5 pr-3 font-normal">{name(l.key ?? "")}</th>
                <td className={`${td} text-right`}>{count(l.calls ?? 0)}</td>
                <td className={`${td} text-right`}>{chf(l.costChf, 4)}</td>
              </tr>
            ))
          )}
        </tbody>
      </table>
    </section>
  );
}

function Spenders({ data, t, chf, count }: { data: OpsCosts; t: T; chf: Chf; count: (n: number) => string }) {
  const accounts = data.accounts ?? [];
  const projects = data.projects ?? [];
  return (
    <div className="grid gap-4">
      <section className={`${ui.card} overflow-x-auto`}>
        <table className="w-full min-w-[32rem] text-left text-sm">
          <caption className="mb-2 text-left font-semibold">{t("accounts")}</caption>
          <thead className="text-xs text-fg-3">
            <tr>
              <th scope="col" className={th}>{t("account")}</th>
              <th scope="col" className={th}>{t("plan")}</th>
              <th scope="col" className={`${th} text-right`}>{t("answers")}</th>
              <th scope="col" className={`${th} text-right`}>{t("cost")}</th>
              <th scope="col" className={`${th} text-right`}>{t("costPerAnswer")}</th>
            </tr>
          </thead>
          <tbody>
            {accounts.length === 0 ? (
              <tr>
                <td colSpan={5} className="py-1.5 text-fg-3">{t("none")}</td>
              </tr>
            ) : (
              accounts.map((a) => (
                <tr key={a.accountId} className="border-t border-line">
                  <th scope="row" className="py-1.5 pr-3 font-normal break-all">{a.name}</th>
                  <td className={td}>{a.planId}</td>
                  <td className={`${td} text-right`}>{count(a.answers ?? 0)}</td>
                  <td className={`${td} text-right`}>{chf(a.costChf, 4)}</td>
                  <td className={`${td} text-right`}>{chf(a.costPerAnswerChf, 4)}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </section>
      <section className={`${ui.card} overflow-x-auto`}>
        <table className="w-full min-w-[28rem] text-left text-sm">
          <caption className="mb-2 text-left font-semibold">{t("projects")}</caption>
          <thead className="text-xs text-fg-3">
            <tr>
              <th scope="col" className={th}>{t("project")}</th>
              <th scope="col" className={`${th} text-right`}>{t("answers")}</th>
              <th scope="col" className={`${th} text-right`}>{t("cost")}</th>
              <th scope="col" className={`${th} text-right`}>{t("costPerAnswer")}</th>
            </tr>
          </thead>
          <tbody>
            {projects.length === 0 ? (
              <tr>
                <td colSpan={4} className="py-1.5 text-fg-3">{t("none")}</td>
              </tr>
            ) : (
              projects.map((p) => (
                <tr key={p.projectId} className="border-t border-line">
                  <th scope="row" className="py-1.5 pr-3 font-normal break-all">{p.domain}</th>
                  <td className={`${td} text-right`}>{count(p.answers ?? 0)}</td>
                  <td className={`${td} text-right`}>{chf(p.costChf, 4)}</td>
                  <td className={`${td} text-right`}>{chf(p.costPerAnswerChf, 4)}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </section>
    </div>
  );
}
