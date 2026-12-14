import type { Plan } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";

import { Badge, Tag } from "@/components/ui/badge";
import { IconTile } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { featureSize, measuredLanguages, NOT_SHIPPED, PLAN_FEATURES, planEngines, usedOf, type PlanUsage } from "@/lib/plan-change";
import { planValue } from "@/lib/plan-text";

/** Every feature of the plan at a glance: coloured by kind, the limit large, and a meter of what is in use (REQ-31). */
export async function PlanIncludes({ plan, usage }: { plan: Plan; usage: PlanUsage }) {
  const [t, tPrice, tEngine, tLanguage, format] = await Promise.all([
    getTranslations("Billing"),
    getTranslations("Pricing"),
    getTranslations("Engines"),
    getTranslations("Languages"),
    getFormatter(),
  ]);
  const features = PLAN_FEATURES.filter((f) => featureSize(plan, f) > 0 || f === "scans");

  return (
    <section aria-labelledby="includes" className="flex flex-col gap-3">
      <h2 id="includes" className={ui.h2}>
        {t("includesTitle")}
      </h2>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-4">
        {features.map((feature) => {
          const soon = NOT_SHIPPED.has(feature);
          const used = soon ? null : usedOf(feature, usage);
          const limit = featureSize(plan, feature);
          const share = used === null || !Number.isFinite(limit) ? null : Math.min(100, (used / limit) * 100);
          const meter = share === null || used === null ? "" : used > limit ? "bg-bad" : share >= 90 ? "bg-warn" : "bg-good";
          const hint = feature === "scans" && plan.scanFrequency === "once" ? t("hint.scanOnce") : feature === "engines" ? null : t(`hint.${feature}`);
          return (
            <li key={feature} title={hint ?? undefined} className={`${ui.card} flex min-w-0 flex-col gap-2.5 p-3.5`}>
              <div className="flex items-center gap-2.5">
                <IconTile name={feature} className={`size-9 ${soon ? "opacity-60" : ""}`} />
                <h3 className="min-w-0 text-sm leading-tight font-medium text-fg-2">{t(`short.${feature}`)}</h3>
              </div>
              <p className={`font-display text-3xl leading-none font-bold ${soon ? "text-fg-3" : ""}`}>{planValue(plan, feature, tPrice, format)}</p>
              {hint && <p className="sr-only">{hint}</p>}
              {feature === "engines" && (
                <p className="mt-auto flex flex-wrap gap-1">
                  {planEngines(plan.id).map((e) => (
                    <Tag key={e}>{tEngine(e)}</Tag>
                  ))}
                </p>
              )}
              {feature === "languages" && usage.projects > 0 && (
                <p className="flex flex-wrap gap-1">
                  {measuredLanguages(usage).map((l) => (
                    <Tag key={l} title={tLanguage(l)}>
                      <span aria-hidden="true">{l.toUpperCase()}</span>
                      <span className="sr-only">{tLanguage(l)}</span>
                    </Tag>
                  ))}
                </p>
              )}
              {soon && (
                <p className="mt-auto">
                  <Badge icon="calendar">{t("soon")}</Badge>
                </p>
              )}
              {share !== null && used !== null && (
                <div className="mt-auto flex flex-col gap-1">
                  <span aria-hidden="true" className="h-1.5 overflow-hidden rounded-full bg-line-2">
                    <span className={`block h-full rounded-full ${meter}`} style={{ width: `${share}%` }} />
                  </span>
                  <span className="font-data text-xs text-fg-3">{t("used", { used, limit })}</span>
                </div>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
