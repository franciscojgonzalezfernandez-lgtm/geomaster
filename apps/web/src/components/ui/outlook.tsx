import { useTranslations } from "next-intl";

import type {
  OutlookMarker,
  OutlookPoint,
  OutlookProjection,
} from "@/lib/outlook";

import { OutlookCanvas } from "./outlook-chart-lazy";

/**
 * GEO Score outlook (specs/web-design REQ-9): the canvas plume with a key and the same numbers as a
 * table for screen readers, so the chart is never the only way to read the trend.
 */
export function Outlook({
  points,
  markers = [],
  projection,
  height = 260,
}: {
  points: OutlookPoint[];
  markers?: OutlookMarker[];
  projection?: OutlookProjection;
  height?: number;
}) {
  const t = useTranslations("Outlook");
  const tData = useTranslations("Data");
  const projectionLabel = projection
    ? tData("range", { low: projection.low, high: projection.high })
    : undefined;
  return (
    <figure className="flex flex-col gap-3">
      <div style={{ height }}>
        <OutlookCanvas
          points={points}
          markers={markers}
          projection={projection}
          projectionLabel={projectionLabel}
          height={height}
        />
      </div>
      <figcaption className="flex flex-wrap gap-x-5 gap-y-1.5 text-xs text-fg-2">
        <span className="inline-flex items-center gap-2">
          <span className="h-0.5 w-4 bg-you" aria-hidden="true" />
          {t("score")}
        </span>
        <span className="inline-flex items-center gap-2">
          <span className="h-2 w-4 bg-you/25" aria-hidden="true" />
          {t("band")}
        </span>
        {projection && (
          <span className="inline-flex items-center gap-2">
            <span
              className="h-0.5 w-4 bg-[repeating-linear-gradient(90deg,var(--gm-fg-2)_0_4px,transparent_4px_7px)]"
              aria-hidden="true"
            />
            {t("projection")}
          </span>
        )}
        {markers.length > 0 && (
          <span className="inline-flex items-center gap-2">
            <span className="h-3 w-0.5 bg-fg-3" aria-hidden="true" />
            {t("versionChange")}
          </span>
        )}
      </figcaption>
      {/* sr-only on the wrapper: a table ignores the 1px box and would widen the page. */}
      <div className="sr-only">
        <table>
          <caption>{t("tableCaption")}</caption>
          <thead>
            <tr>
              <th scope="col">{t("period")}</th>
              <th scope="col">{t("score")}</th>
              <th scope="col">{t("band")}</th>
            </tr>
          </thead>
          <tbody>
            {points.map((p, i) => {
              const marker = markers.find((m) => m.at === i);
              return (
                <tr key={p.label}>
                  <th scope="row">
                    {p.label}
                    {marker && ` (${t("versionChange")}: ${marker.label})`}
                  </th>
                  <td>{p.value}</td>
                  <td>{tData("range", { low: p.low, high: p.high })}</td>
                </tr>
              );
            })}
            {projection && (
              <tr>
                <th scope="row">{t("projection")}</th>
                <td />
                <td>{projectionLabel}</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </figure>
  );
}
