import { getFormatter, getTranslations } from "next-intl/server";

import { InsufficientData, RangeStat } from "@/components/ui/data";
import { Outlook } from "@/components/ui/outlook";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import type { CoreClient } from "@/lib/core";
import { outlookData, scoreCard, windowNote } from "@/lib/overview";

type Engine = "openai" | "gemini" | "claude";
type ChangeKind = "formula" | "extractor" | "resolver" | "model";

/**
 * Overview outlook card (specs/dashboard T2): GEO Score with its 95 % range and the trend plume
 * (REQ-9), InsufficientData (REQ-12), the empty state (REQ-13) and the partial-window note (REQ-14).
 * Summary and history are fetched in parallel; a failed history never hides the score.
 */
export async function OutlookCard({
  core,
  projectId,
  hasPrompts,
  scanning,
}: {
  core: CoreClient;
  projectId: string;
  hasPrompts: boolean;
  scanning: boolean;
}) {
  const path = { params: { path: { projectId } } };
  const [summary, history, t, tEngine, format] = await Promise.all([
    core.GET("/v1/projects/{projectId}/score", path),
    core.GET("/v1/projects/{projectId}/score/history", path),
    getTranslations("Overview"),
    getTranslations("Engines"),
    getFormatter(),
  ]);

  if (!summary.data) {
    return (
      <p role="alert" className={ui.error}>
        {t("loadError")}
      </p>
    );
  }

  const card = scoreCard(summary.data);
  if (card.kind === "empty") {
    const message = card.scanning || scanning ? t("emptyScanning") : hasPrompts ? t("emptyScan") : t("emptyPrompts");
    return (
      <section aria-labelledby="score-heading" className={`${ui.card} flex flex-col gap-3`}>
        <h2 id="score-heading" className={ui.h2}>
          {t("emptyTitle")}
        </h2>
        <p className="text-fg-2">{message}</p>
        {!hasPrompts && !scanning && (
          <Link href={`/projects/${projectId}/prompts`} className={`${ui.buttonSecondary} self-start`}>
            {t("goToPrompts")}
          </Link>
        )}
      </section>
    );
  }

  const outlook = outlookData(
    history.data,
    (iso) => format.dateTime(new Date(iso), { day: "numeric", month: "short" }),
    (c) => t(`change.${(c.kind ?? "formula") as ChangeKind}`, { to: c.to ?? "", engine: tEngine((c.engine ?? "openai") as Engine) }),
  );
  const note = windowNote(summary.data);
  const scans = summary.data.window?.length ?? 0;

  return (
    <section aria-labelledby="score-heading" className={`${ui.card} grid gap-8 min-[1100px]:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]`}>
      <div className="flex flex-col gap-4">
        <h2 id="score-heading" className={ui.h2}>
          {t("scoreTitle")}
        </h2>
        {card.kind === "score" ? (
          <RangeStat value={card.value} low={card.low} high={card.high} label={t("scoreTitle")} />
        ) : (
          <InsufficientData count={card.count} min={card.min} />
        )}
        <p className={ui.muted}>{t("basis", { answers: summary.data.answers ?? 0, scans })}</p>
        {note && (
          <ul className="flex flex-col gap-1 text-sm text-warn">
            {note.partialScans > 0 && <li>{t("partialScans", { count: note.partialScans })}</li>}
            {note.withoutData > 0 && <li>{t("withoutData", { count: note.withoutData })}</li>}
          </ul>
        )}
      </div>
      <div className="flex min-w-0 flex-col gap-3">
        <h3 className="text-sm font-semibold tracking-wide text-fg-2 uppercase">{t("trendTitle")}</h3>
        {outlook.points.length >= 2 ? (
          <Outlook points={outlook.points} markers={outlook.markers} projection={outlook.projection} />
        ) : (
          <p className={ui.muted}>{t("trendEmpty")}</p>
        )}
        {history.data?.limitedByPlan && <p className={ui.muted}>{t("historyLimited")}</p>}
      </div>
    </section>
  );
}
