import type { components } from "@geomaster/api-contract";
import { getPlan, type PlanId } from "@geomaster/plans";
import { getFormatter, getTranslations } from "next-intl/server";

import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import type { AppLocale } from "@/i18n/routing";
import { coreFor } from "@/lib/core";
import { scanAvailability } from "@/lib/next-scan";
import { requireSession } from "@/lib/session";

import { startScan } from "./actions";
import { ScanButton } from "./scan-controls";

/**
 * "Scan now" in the project header, on every view (scan-engine REQ-23). When the plan does not allow
 * another scan yet, the button is disabled and the line below says when the next one runs, or how to get one.
 */
export async function ScanNow({ locale, projectId, scans }: { locale: AppLocale; projectId: string; scans: components["schemas"]["ScanView"][] }) {
  const session = await requireSession(locale);
  const core = await coreFor(session);
  const [t, format, account] = await Promise.all([getTranslations("Project"), getFormatter(), core.GET("/v1/account")]);
  const action = startScan.bind(null, locale, projectId);
  // Without the plan, offer the button: core refuses with the reason if the plan does not allow it.
  const next = account.data ? scanAvailability(scans, getPlan((account.data.planId ?? "free") as PlanId).scanFrequency) : { kind: "now" as const };
  if (next.kind === "now") return <ScanButton action={action} active={false} />;
  return (
    <div className="flex flex-col items-start gap-2 sm:items-end">
      <ScanButton action={action} active describedBy="next-scan" />
      <p id="next-scan" className={`text-sm ${ui.muted}`}>
        {next.kind === "from" ? (
          <>
            {t("nextScan")}{" "}
            <time dateTime={next.date.toISOString()}>{format.dateTime(next.date, { weekday: "long", day: "numeric", month: "long" })}</time>
          </>
        ) : (
          <>
            {t("scanUsed")}{" "}
            <Link href="/settings/billing" className={ui.link}>
              {t("scanUsedPlans")}
            </Link>
          </>
        )}
      </p>
    </div>
  );
}
