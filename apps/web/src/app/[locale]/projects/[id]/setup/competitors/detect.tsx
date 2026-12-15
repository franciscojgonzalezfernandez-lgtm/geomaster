"use client";

import { useTranslations } from "next-intl";
import { useEffect, useRef, useState, type ReactNode } from "react";

import { ui } from "@/components/ui/styles";

/**
 * Finds the competitors on arrival and stores them (onboarding-agent T12, REQ-28): the user types
 * nothing. The action refreshes the page, which then lists what was stored. When nothing was found,
 * `children` (the manual form) opens instead, so the user is never stuck.
 */
export function DetectCompetitors({
  detect,
  children,
}: {
  detect: () => Promise<{ added: number; error?: "unavailable" }>;
  children: ReactNode;
}) {
  const t = useTranslations("Setup");
  const [outcome, setOutcome] = useState<"none" | "unavailable" | null>(null);
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return; // React runs effects twice in development; this one is billed
    started.current = true;
    detect().then(
      (r) => r.added === 0 && setOutcome(r.error ?? "none"),
      () => setOutcome("unavailable"),
    );
  }, [detect]);

  if (outcome) {
    return (
      <div className="flex flex-col gap-4">
        <p role="status" className="text-sm text-fg-2">
          {t(`competitors.${outcome}`)}
        </p>
        {children}
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-3">
      <p role="status" className="text-sm text-fg-2">
        {t("competitors.detecting")}
      </p>
      <div aria-hidden="true" className="flex flex-wrap gap-2">
        {[28, 20, 24].map((w, i) => (
          <span key={i} className={`h-8 animate-pulse rounded-sm bg-line motion-reduce:animate-none`} style={{ width: `${w * 4}px` }} />
        ))}
      </div>
      <span className={ui.muted}>{t("competitors.detectingHint")}</span>
    </div>
  );
}
