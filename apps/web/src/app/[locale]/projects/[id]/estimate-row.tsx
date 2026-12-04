import type { components } from "@geomaster/api-contract";
import type { ReactNode } from "react";

import { InsufficientData, WhiskerRow, type Kind } from "@/components/ui/data";

type Estimate = components["schemas"]["EstimateView"];

/** A WhiskerRow for a sufficient estimate, otherwise the label with InsufficientData (dashboard REQ-12). */
export function EstimateRow({ label, sub, estimate, min, kind = "percent", children }: {
  label: string;
  sub?: string;
  estimate: Estimate | undefined;
  min?: number;
  kind?: Kind;
  children?: ReactNode;
}) {
  const e = estimate;
  if (e?.sufficient && e.value != null && e.low != null && e.high != null) {
    return <WhiskerRow label={label} sub={sub} value={e.value} low={e.low} high={e.high} kind={kind} />;
  }
  return (
    <div className="grid grid-cols-1 items-center gap-x-3 gap-y-1 text-sm sm:grid-cols-[8.5rem_minmax(0,1fr)]">
      <div>
        <p className="font-semibold text-fg">{label}</p>
        {sub && <p className="text-xs text-fg-3">{sub}</p>}
      </div>
      {children ?? <InsufficientData count={e?.n ?? 0} min={min} />}
    </div>
  );
}
