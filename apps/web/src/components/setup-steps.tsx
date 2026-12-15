import { getTranslations } from "next-intl/server";

import { Icon } from "@/components/ui/icons";

const STEPS = ["profile", "competitors", "scan"] as const;

/**
 * Where the user is in the guided first run (onboarding-agent T7, REQ-20): profile → competitors →
 * first scan. Done steps carry a check and a spoken "done", so the state is never colour alone.
 */
export async function SetupSteps({ current }: { current: (typeof STEPS)[number] }) {
  const t = await getTranslations("Setup");
  const at = STEPS.indexOf(current);
  return (
    <nav aria-label={t("label")}>
      <ol className="flex items-center gap-2 font-data text-xs text-fg-3">
        {STEPS.map((step, i) => (
          <li key={step} aria-current={i === at ? "step" : undefined} className={`flex items-center gap-2 ${i > 0 ? "flex-1" : ""}`}>
            {i > 0 && <span aria-hidden="true" className={`h-px flex-1 ${i <= at ? "bg-you" : "bg-line-2"}`} />}
            <span
              className={`grid size-6 shrink-0 place-items-center rounded-full border ${
                i < at ? "border-good bg-good/10 text-good" : i === at ? "border-you bg-you text-you-ink" : "border-line-2"
              }`}
            >
              {i < at ? <Icon name="check" className="size-3.5" /> : <span aria-hidden="true">{i + 1}</span>}
            </span>
            <span className={i === at ? "font-semibold text-fg" : "max-sm:sr-only"}>
              {t(`steps.${step}`)}
              {i < at && <span className="sr-only"> · {t("done")}</span>}
            </span>
          </li>
        ))}
      </ol>
    </nav>
  );
}
