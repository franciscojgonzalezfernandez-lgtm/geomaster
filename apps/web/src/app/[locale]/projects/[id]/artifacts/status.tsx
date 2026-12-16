import { useTranslations } from "next-intl";

import { Badge } from "@/components/ui/badge";

/** Status in one glance: tint, icon and word (web-design REQ-4); "edited" when the user changed it. */
export function ArtifactStatus({ status, edited }: { status?: string; edited?: boolean }) {
  const t = useTranslations("Artifacts");
  return (
    <>
      {status === "ready" ? (
        <Badge tone="good" icon="check">
          {t("status.ready")}
        </Badge>
      ) : status === "failed" ? (
        <Badge tone="bad" icon="minus">
          {t("status.failed")}
        </Badge>
      ) : (
        <Badge tone="warn" icon="history">
          {t("status.generating")}
        </Badge>
      )}
      {edited && <Badge tone="you">{t("edited")}</Badge>}
    </>
  );
}
