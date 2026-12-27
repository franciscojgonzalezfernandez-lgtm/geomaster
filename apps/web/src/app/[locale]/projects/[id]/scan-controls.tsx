"use client";

import { useTranslations } from "next-intl";
import { useRouter } from "next/navigation";
import { useActionState, useEffect } from "react";

import { ui } from "@/components/ui/styles";
import type { StartScanState } from "@/lib/scan-errors";

const primaryButton = ui.buttonPrimary;

/**
 * "Scan now" (REQ-16). Disabled while a scan is in progress or not yet allowed; refusals are shown as an alert. On a first
 * scan core may suggest the prompts before starting (onboarding-agent REQ-21), so the wait gets its own label.
 */
export function ScanButton({
  action,
  active,
  firstScan = false,
  describedBy,
}: {
  action: (prev: StartScanState) => Promise<StartScanState>;
  active: boolean;
  firstScan?: boolean;
  describedBy?: string;
}) {
  const t = useTranslations("Project");
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col items-start gap-2">
      <button type="submit" disabled={pending || active} aria-describedby={describedBy} className={primaryButton}>
        {pending ? (firstScan ? t("scanPreparing") : t("scanStarting")) : t("scanNow")}
      </button>
      {pending && firstScan && (
        <p role="status" className={ui.muted}>
          {t("scanPreparingHint")}
        </p>
      )}
      {state.error && (
        <p id="scan-error" role="alert" className={ui.error}>
          {t(`refusals.${state.error}`)}
        </p>
      )}
    </form>
  );
}

/**
 * "Retry failed answers" on a finished scan with failures (REQ-20). Core also retries them on its own
 * (REQ-19); this is for a user who fixed the cause and does not want to wait.
 */
export function RetryButton({ action }: { action: (prev: StartScanState) => Promise<StartScanState> }) {
  const t = useTranslations("Project");
  const [state, formAction, pending] = useActionState(action, {});
  return (
    <form action={formAction} className="flex flex-col items-start gap-2">
      <button type="submit" disabled={pending} className={ui.buttonSecondary}>
        {pending ? t("retrying") : t("retryFailed")}
      </button>
      {state.error && (
        <p role="alert" className={ui.error}>
          {t(`refusals.${state.error}`)}
        </p>
      )}
    </form>
  );
}

/** Re-renders the server page every few seconds while a scan is queued or running (REQ-17 progress). */
export function AutoRefresh({ active, intervalMs = 3000 }: { active: boolean; intervalMs?: number }) {
  const router = useRouter();
  useEffect(() => {
    if (!active) return;
    const id = setInterval(() => router.refresh(), intervalMs);
    return () => clearInterval(id);
  }, [active, intervalMs, router]);
  return null;
}
