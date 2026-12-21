import { getTranslations } from "next-intl/server";

import { Badge, STRIPE, Tag } from "@/components/ui/badge";
import { RangeBar } from "@/components/ui/data";
import { Icon } from "@/components/ui/icons";
import { Count, LevelMeter, type Level } from "@/components/ui/meter";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { technicalCheck } from "@/lib/audit";
import {
  levelTone,
  priorityTone,
  statusTargets,
  statusTone,
  templateArgs,
  type RecStatus,
  type RecommendationSummary,
} from "@/lib/recommendations";

import { changeRecommendationStatus } from "../actions";
import { StatusControl } from "./status-control";

type Lang = "en" | "de" | "fr" | "es";

/**
 * One recommendation as a card (REQ-22), read at a glance: priority as stripe and badge, status badge,
 * language and engine tags, point range, level meters, and one-click status moves.
 */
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

  const lang = (rec.measurementLocale ?? "en") as Lang;
  const meter = (kind: "impact" | "effort" | "confidence") => {
    const l = (rec[kind] ?? "low") as Level;
    return <LevelMeter label={t(`${kind}Word`)} level={l} word={t(`level.${l}`)} tone={levelTone(kind, l)} />;
  };

  return (
    <article className={`${ui.card} ${STRIPE[priorityTone(rec.priorityLabel)]} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-center gap-2">
        <Badge tone={priorityTone(rec.priorityLabel)}>{t(`priority.${rec.priorityLabel ?? "p3"}`)}</Badge>
        <Badge tone={statusTone(status)} icon={status === "done" || status === "verified" ? "check" : undefined}>
          {t(`status.${status}`)}
        </Badge>
        <Tag title={t("measuredIn", { language: tLang(lang) })}>{lang.toUpperCase()}</Tag>
        {(rec.engines ?? []).map((e) => (
          <Tag key={e}>{tEngine(e as never)}</Tag>
        ))}
        <div className="ml-auto w-40 shrink-0">
          <RangeBar low={rec.pointsLow ?? 0} high={rec.pointsHigh ?? 0} max={max} />
        </div>
      </div>
      <Heading className="text-base font-semibold text-fg">
        <Link href={`/projects/${projectId}/recommendations/${rec.id}`} className={ui.link}>
          {title}
        </Link>
      </Heading>
      <ul className="flex flex-wrap items-center gap-x-4 gap-y-2" aria-label={t("details")}>
        <li>{meter("impact")}</li>
        <li>{meter("effort")}</li>
        <li>{meter("confidence")}</li>
        <li>
          <Count icon={<Icon name="answers" className="size-3.5" />} value={rec.affectedAnswers ?? 0} text={t("affected", { count: rec.affectedAnswers ?? 0 })} />
        </li>
        {(rec.scansOpen ?? 0) > 1 && (
          <li>
            <Count icon={<Icon name="history" className="size-3.5" />} value={rec.scansOpen ?? 0} text={t("scansOpen", { count: rec.scansOpen ?? 0 })} />
          </li>
        )}
      </ul>
      <StatusControl
        action={changeRecommendationStatus.bind(null, locale, projectId, rec.id ?? "")}
        targets={statusTargets(status, verification)}
      />
    </article>
  );
}

type T = Awaited<ReturnType<typeof getTranslations<"Recommendations">>>;

/** Model-written title, or the localized template for the type and target (REQ-8). */
export function recTitle(rec: RecommendationSummary, t: T, names: Parameters<typeof templateArgs>[1]): string {
  if (rec.textSource === "model" && rec.title) return rec.title;
  const check = technicalCheck(rec.type, rec.target);
  if (check) return t(`technicalChecks.${check}.title`);
  const args = templateArgs(rec.target, names);
  return t(`types.${rec.type ?? "technical"}.title`, args);
}
