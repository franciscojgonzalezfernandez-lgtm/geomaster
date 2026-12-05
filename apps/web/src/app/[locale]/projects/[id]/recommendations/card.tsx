import { getTranslations } from "next-intl/server";

import { RangeBar } from "@/components/ui/data";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { statusTargets, templateArgs, type RecStatus, type RecommendationSummary } from "@/lib/recommendations";

import { changeRecommendationStatus } from "../actions";
import { StatusControl } from "./status-control";

type Lang = "en" | "de" | "fr" | "es";

/** One recommendation as a card (REQ-22): title, range, chips, status control, link to the detail. */
export async function RecommendationCard({
  locale,
  projectId,
  rec,
  max,
  verification,
  headingLevel = 3,
}: {
  locale: string;
  projectId: string;
  rec: RecommendationSummary;
  max: number;
  verification: boolean;
  headingLevel?: 2 | 3;
}) {
  const [t, tTopic, tEngine, tLang] = await Promise.all([
    getTranslations("Recommendations"),
    getTranslations("Project.topics"),
    getTranslations("Engines"),
    getTranslations("Languages"),
  ]);
  const title = recTitle(rec, t, { topic: (x) => tTopic(x as never), engine: (x) => tEngine(x as never) });
  const status = (rec.status ?? "open") as RecStatus;
  const Heading = headingLevel === 2 ? "h2" : "h3";
  const level = (l?: string) => t(`level.${(l ?? "low") as "low" | "medium" | "high"}`);

  return (
    <article className={`${ui.card} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex min-w-0 flex-col gap-1">
          <p className="font-data text-xs text-fg-3">
            {t(`priority.${rec.priorityLabel ?? "p3"}`)} · {t(`status.${status}`)}
          </p>
          <Heading className="text-base font-semibold text-fg">
            <Link href={`/projects/${projectId}/recommendations/${rec.id}`} className={ui.link}>
              {title}
            </Link>
          </Heading>
        </div>
        <div className="w-40 shrink-0">
          <RangeBar low={rec.pointsLow ?? 0} high={rec.pointsHigh ?? 0} max={max} />
        </div>
      </div>
      <ul className="flex flex-wrap gap-2" aria-label={t("details")}>
        <li className={ui.chip}>{t("impact", { level: level(rec.impact) })}</li>
        <li className={ui.chip}>{t("effort", { level: level(rec.effort) })}</li>
        <li className={ui.chip}>{t("confidence", { level: level(rec.confidence) })}</li>
        <li className={ui.chip}>{t("measuredIn", { language: tLang((rec.measurementLocale ?? "en") as Lang) })}</li>
        <li className={ui.chip}>{t("affected", { count: rec.affectedAnswers ?? 0 })}</li>
        {(rec.scansOpen ?? 0) > 1 && <li className={ui.chip}>{t("scansOpen", { count: rec.scansOpen ?? 0 })}</li>}
      </ul>
      <StatusControl
        action={changeRecommendationStatus.bind(null, locale, projectId, rec.id ?? "")}
        status={status}
        targets={statusTargets(status, verification)}
      />
    </article>
  );
}

type T = Awaited<ReturnType<typeof getTranslations<"Recommendations">>>;

/** Model-written title, or the localized template for the type and target (REQ-8). */
export function recTitle(rec: RecommendationSummary, t: T, names: Parameters<typeof templateArgs>[1]): string {
  if (rec.textSource === "model" && rec.title) return rec.title;
  const args = templateArgs(rec.target, names);
  return t(`types.${rec.type ?? "technical"}.title`, args);
}
