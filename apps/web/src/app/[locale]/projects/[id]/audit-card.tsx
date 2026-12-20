import { getFormatter, getTranslations } from "next-intl/server";

import { Badge } from "@/components/ui/badge";
import { ui } from "@/components/ui/styles";
import { checkDetail, isAuditCheck, outcomeTone } from "@/lib/audit";
import type { coreFor } from "@/lib/core";

import { rerunAudit } from "./actions";
import { AuditRerunButton } from "./audit-rerun";

type Core = Awaited<ReturnType<typeof coreFor>>;

/**
 * The web audit on the overview (web-audit REQ-10): the technical score, each check with what decided it,
 * the state of the latest run and "Check again". The score is the GEO Score's T axis.
 */
export async function AuditCard({ core, locale, projectId }: { core: Core; locale: string; projectId: string }) {
  const [t, tLang, format, audit] = await Promise.all([
    getTranslations("Audit"),
    getTranslations("Languages"),
    getFormatter(),
    core.GET("/v1/projects/{projectId}/audit", { params: { path: { projectId } } }),
  ]);
  if (!audit.data) return null;
  const { latest, run } = audit.data;
  const busy = run?.status === "queued" || run?.status === "running";
  const languageName = (code: string) => (["en", "de", "fr", "es"].includes(code) ? tLang(code as "en") : code.toUpperCase());

  return (
    <section aria-labelledby="audit-heading" className={`${ui.card} flex flex-col gap-4`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex flex-col gap-1">
          <h2 id="audit-heading" className={ui.h2}>
            {t("title")}
          </h2>
          <p className={ui.muted}>{t("intro")}</p>
        </div>
        {latest?.score != null && (
          <p className="flex flex-col items-end">
            <span className="font-data text-2xl font-semibold text-fg">{t("score", { score: format.number(latest.score, { maximumFractionDigits: 0 }) })}</span>
            <span className={ui.muted}>{t("scoreLabel")}</span>
          </p>
        )}
      </div>

      {latest ? (
        <ul className="flex flex-col divide-y divide-line">
          {(latest.checks ?? []).filter((c) => isAuditCheck(c.id)).map((c) => {
            const detail = checkDetail(c, languageName);
            return (
              <li key={c.id} className="flex flex-wrap items-start justify-between gap-2 py-2">
                <div className="flex min-w-0 flex-col gap-0.5">
                  <span className="text-sm font-semibold text-fg">{t(`checks.${c.id as "ai_bots"}`)}</span>
                  {detail && (
                    <span className="text-sm text-fg-2">
                      {"values" in detail ? t(`details.${detail.key}`, detail.values as never) : t(`details.${detail.key}`)}
                    </span>
                  )}
                </div>
                <Badge tone={outcomeTone(c.outcome)} icon={c.outcome === "pass" ? "check" : undefined}>
                  {t(`outcome.${c.outcome ?? "fail"}`)}
                </Badge>
              </li>
            );
          })}
        </ul>
      ) : (
        !busy && <p className="text-sm text-fg-2">{t("none")}</p>
      )}

      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className={ui.muted} role={busy ? "status" : undefined}>
          {busy
            ? t("inProgress")
            : run?.status === "failed"
              ? t("failed")
              : latest?.auditedAt
                ? t("auditedAt", { date: format.dateTime(new Date(latest.auditedAt), { dateStyle: "medium" }) })
                : null}
        </p>
        <AuditRerunButton action={rerunAudit.bind(null, locale, projectId)} busy={busy} />
      </div>
    </section>
  );
}
