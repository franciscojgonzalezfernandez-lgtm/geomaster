import type { components } from "@geomaster/api-contract";
import { getFormatter, getTranslations } from "next-intl/server";

import { HitsBar, InsufficientData, ShareBars, WhiskerRow, WhiskerScale } from "@/components/ui/data";
import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { answersHref, type AnswerFilters } from "@/lib/answers";
import { shareRows } from "@/lib/overview";

type Summary = components["schemas"]["ScoreSummaryView"];
type Estimate = components["schemas"]["EstimateView"];
type Axis = "presence" | "prominence" | "share_of_voice" | "authority" | "technical";
type Engine = "openai" | "gemini" | "claude";

const sufficient = (e: Estimate | undefined): e is Estimate & { value: number; low: number; high: number } =>
  !!e?.sufficient && e.value != null && e.low != null && e.high != null;

/**
 * Overview breakdown (dashboard T3): the five axes as WhiskerRows with weights (REQ-10), each
 * engine's answers as a HitsBar with its presence range, and share of voice as ShareBars (REQ-11).
 * Insufficient figures show InsufficientData with the count (REQ-12).
 */
export async function Breakdown({ summary, base, scope }: { summary: Summary; base: string; scope: AnswerFilters }) {
  const [t, tEngine, format] = await Promise.all([getTranslations("Overview"), getTranslations("Engines"), getFormatter()]);
  const min = summary.minAnswers ?? undefined;
  const pct = (w: number) => format.number(w, { style: "percent", maximumFractionDigits: 0 });
  const shares = shareRows(summary.shareOfVoice ?? []);
  const own = (summary.shareOfVoice ?? []).find((s) => s.kind === "own");
  const mentions = (summary.shareOfVoice ?? []).reduce((n, s) => n + (s.mentions ?? 0), 0);

  return (
    <>
      <section aria-labelledby="axes-heading" className={`${ui.card} flex flex-col gap-4`}>
        <h2 id="axes-heading" className={ui.h2}>
          {t("axesTitle")}
        </h2>
        <div className="flex flex-col gap-3">
          {(summary.axes ?? []).map((a) => {
            const label = t(`axes.${(a.axis ?? "presence") as Axis}`);
            const sub = t("weight", { weight: pct(a.weight ?? 0) });
            if (a.status === "pending") {
              return <AxisNote key={a.axis} label={label} sub={sub} note={t("pendingAudit")} />;
            }
            if (a.status !== "ok" || !sufficient(a.estimate)) {
              return (
                <AxisNote key={a.axis} label={label} sub={sub}>
                  <InsufficientData count={a.estimate?.n ?? 0} min={min} />
                </AxisNote>
              );
            }
            return <WhiskerRow key={a.axis} label={label} sub={sub} value={a.estimate.value} low={a.estimate.low} high={a.estimate.high} />;
          })}
          <WhiskerScale />
        </div>
        <p className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
          <Link href={answersHref(base, { ...scope, mentioned: true })} className={`text-fg-2 ${ui.link}`}>
            {t("answersNamingYou")}
          </Link>
          <Link href={answersHref(base, scope)} className={`text-fg-2 ${ui.link}`}>
            {t("allAnswers")}
          </Link>
        </p>
      </section>

      <div className="grid gap-6 min-[1100px]:grid-cols-2">
        <section aria-labelledby="engines-heading" className={`${ui.card} flex flex-col gap-4`}>
          <h2 id="engines-heading" className={ui.h2}>
            {t("enginesTitle")}
          </h2>
          {(summary.engines ?? []).length === 0 ? (
            <p className={ui.muted}>{t("noEngines")}</p>
          ) : (
            (summary.engines ?? []).map((e) => {
              const name = tEngine((e.engine ?? "openai") as Engine);
              return (
                <div key={e.engine} className="flex flex-col gap-2 border-t border-line pt-4 first:border-t-0 first:pt-0">
                  <h3 className="flex flex-wrap items-baseline justify-between gap-2 font-semibold">
                    <span>{name}</span>
                    {e.model && <span className="font-data text-xs font-normal text-fg-3">{e.model}</span>}
                  </h3>
                  <HitsBar total={e.answers ?? 0} hits={e.hits ?? 0}>
                    <Link
                      href={answersHref(base, { ...scope, engine: e.engine })}
                      aria-label={t("engineAnswers", { engine: name })}
                      title={t("engineAnswers", { engine: name })}
                      className="grid size-7 shrink-0 place-items-center rounded-sm border border-line-2 text-fg-2 hover:bg-panel-2 hover:text-fg"
                    >
                      <Icon name="arrow" className="size-4" />
                    </Link>
                  </HitsBar>
                  {sufficient(e.presence) ? (
                    <WhiskerRow label={t("axes.presence")} value={e.presence.value} low={e.presence.low} high={e.presence.high} kind="percent" />
                  ) : (
                    <InsufficientData count={e.presence?.n ?? e.answers ?? 0} min={min} />
                  )}
                </div>
              );
            })
          )}
        </section>

        <section aria-labelledby="share-heading" className={`${ui.card} flex flex-col gap-4`}>
          <h2 id="share-heading" className={ui.h2}>
            {t("shareTitle")}
          </h2>
          {shares.length === 0 || !sufficient(own?.share) ? (
            <InsufficientData count={own?.share?.n ?? mentions} min={min} />
          ) : (
            <ShareBars rows={shares} />
          )}
          {shares.some((r) => r.brandId) && (
            <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm">
              {shares
                .filter((r) => r.brandId)
                .map((r) => (
                  <li key={r.brandId}>
                    <Link href={answersHref(base, { ...scope, brandId: r.brandId })} className={`text-fg-2 ${ui.link}`}>
                      {t("brandAnswers", { brand: r.name })}
                    </Link>
                  </li>
                ))}
            </ul>
          )}
          {(summary.untrackedMentions ?? 0) > 0 && (
            <p className={ui.muted}>{t("untracked", { count: summary.untrackedMentions ?? 0 })}</p>
          )}
        </section>
      </div>
    </>
  );
}

function AxisNote({ label, sub, note, children }: { label: string; sub: string; note?: string; children?: React.ReactNode }) {
  return (
    <div className="grid grid-cols-1 items-center gap-x-3 gap-y-1 text-sm sm:grid-cols-[8.5rem_minmax(0,1fr)]">
      <div>
        <p className="font-semibold text-fg">{label}</p>
        <p className="text-xs text-fg-3">{sub}</p>
      </div>
      {note ? <p className="text-fg-2">{note}</p> : children}
    </div>
  );
}
