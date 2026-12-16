import { getTranslations } from "next-intl/server";

import { Tag } from "@/components/ui/badge";
import { Icon } from "@/components/ui/icons";
import { ui } from "@/components/ui/styles";
import { Link } from "@/i18n/navigation";
import { isArtifactType, latestByType, type ArtifactList, type ArtifactType } from "@/lib/artifacts";

import { createArtifact } from "../../actions";
import { ArtifactStatus } from "../../artifacts/status";
import { GenerateButtons } from "./generate-buttons";

/**
 * Generate section of a recommendation (artifacts REQ-21): the types it offers, the month's remaining
 * count, and the newest version of each artifact with its status. Plans without artifacts see a note.
 */
export async function ArtifactsPanel({
  locale,
  projectId,
  recommendationId,
  list,
}: {
  locale: string;
  projectId: string;
  recommendationId: string;
  list: ArtifactList;
}) {
  const t = await getTranslations("Artifacts");
  const types = (list.allowedTypes ?? []).filter(isArtifactType) as ArtifactType[];
  if (types.length === 0) return null;
  const perMonth = list.perMonth;
  const remaining = list.remainingThisMonth;
  const blocked = perMonth === 0;
  const latest = latestByType(list.items ?? []);
  return (
    <section aria-labelledby="rec-artifacts" className={`${ui.card} flex flex-col gap-3`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="rec-artifacts" className={`${ui.h2} flex items-center gap-2`}>
          <Icon name="artifacts" className="size-5 text-you" />
          {t("title")}
        </h2>
        {!blocked && perMonth != null && remaining != null && (
          <span className="flex items-center gap-2 text-xs text-fg-3">
            <span aria-hidden="true" className="h-2 w-24 overflow-hidden rounded-full bg-line">
              <span className="block h-full bg-you" style={{ width: `${Math.round((remaining / Math.max(1, perMonth)) * 100)}%` }} />
            </span>
            {t("remaining", { remaining, perMonth })}
          </span>
        )}
      </div>
      {blocked ? (
        <p className="text-sm text-fg-2">
          {t("planNote")}{" "}
          <Link href="/billing" className="text-you underline underline-offset-4">
            {t("planLink")}
          </Link>
        </p>
      ) : (
        <GenerateButtons
          types={types}
          busy={latest.filter((a) => a.status === "generating").map((a) => a.type as ArtifactType)}
          noneLeft={remaining === 0}
          action={createArtifact.bind(null, locale, projectId, recommendationId)}
        />
      )}
      {latest.length > 0 && (
        <ul className="flex flex-col divide-y divide-line border-t border-line">
          {latest.map((a) => (
            <li key={a.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span className="flex flex-wrap items-center gap-2">
                <Tag>{t(`type.${a.type as ArtifactType}`)}</Tag>
                <Tag>{(a.locale ?? "").toUpperCase()}</Tag>
                <Tag>{t("version", { version: a.version ?? 1 })}</Tag>
                <ArtifactStatus status={a.status} edited={a.edited} />
              </span>
              <Link href={`/projects/${projectId}/artifacts/${a.id}`} className={`${ui.link} text-sm`}>
                {t("open")}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
