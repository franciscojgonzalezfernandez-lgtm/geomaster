"use client";

import dynamic from "next/dynamic";
import type { ComponentProps } from "react";

import type ScanRadarCanvas from "./scan-radar";

/** Mirrors LABEL_GUTTER in scan-radar.tsx without pulling the canvas chunk into this one. */
const LABEL_GUTTER = 48;

type Props = ComponentProps<typeof ScanRadarCanvas> & { label: string };

/** Static rings filling the radar box while the canvas code loads, or if it never does (REQ-17). */
function RadarFallback() {
  return (
    <svg viewBox="0 0 100 100" className="block size-full text-line-2" aria-hidden="true">
      {[44, 30, 17].map((r) => (
        <circle key={r} cx="50" cy="50" r={r} fill="none" stroke="currentColor" strokeWidth="1" vectorEffect="non-scaling-stroke" />
      ))}
    </svg>
  );
}

const Canvas = dynamic(() => import("./scan-radar"), { ssr: false, loading: RadarFallback });

/** Client-only radar, split into its own chunk and loaded after first paint. The box carries the label. */
export function ScanRadar({ label, ...props }: Props) {
  return (
    <div role="img" aria-label={label} style={{ width: props.size + (props.showLabels === false ? 0 : 2 * LABEL_GUTTER), height: props.size }} className="shrink-0">
      <Canvas {...props} />
    </div>
  );
}
