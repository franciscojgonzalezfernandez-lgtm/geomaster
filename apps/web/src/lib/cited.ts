import type { components } from "@geomaster/api-contract";

import type { ShareRow } from "@/components/ui/data";

/** Cited pages helpers (dashboard T9, REQ-6, REQ-16). Pure: core counts, web only maps to props. */

type Domain = components["schemas"]["DomainRow"];

export const CLASSES = ["own", "competitor", "third_party"] as const;
export type CitationClass = (typeof CLASSES)[number];

const SERIES: Record<CitationClass, ShareRow["series"]> = { own: "you", competitor: "rival-1", third_party: "neutral" };

/** The `class` filter from `searchParams`; unknown values are ignored. */
export function parseClass(value: string | string[] | undefined): CitationClass | undefined {
  const v = Array.isArray(value) ? value[0] : value;
  return (CLASSES as readonly string[]).includes(v ?? "") ? (v as CitationClass) : undefined;
}

/**
 * One bar per domain: the share of the filtered answers that cite it (0–100), coloured by class with
 * the own site in the `you` series. Empty when there are no answers.
 */
export function citedRows(domains: Domain[], answers: number): (ShareRow & { domainClass: CitationClass })[] {
  if (answers <= 0) return [];
  return domains.map((d) => {
    const cls = parseClass(d.domainClass) ?? "third_party";
    return { name: d.domain ?? "", share: (100 * (d.answers ?? 0)) / answers, series: SERIES[cls], domainClass: cls };
  });
}
