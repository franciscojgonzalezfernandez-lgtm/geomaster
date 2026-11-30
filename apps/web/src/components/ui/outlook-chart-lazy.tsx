"use client";

import dynamic from "next/dynamic";

/** Empty box of the chart's height while the canvas code loads; the text table carries the data. */
function Placeholder() {
  return <div className="size-full rounded-sm bg-[linear-gradient(0deg,var(--gm-grid)_1px,transparent_1px)] bg-[length:100%_20%]" aria-hidden="true" />;
}

/** Client-only plume, split into its own chunk and loaded after first paint (REQ-17). */
export const OutlookCanvas = dynamic(() => import("./outlook-chart"), { ssr: false, loading: Placeholder });
