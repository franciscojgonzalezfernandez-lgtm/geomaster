"use client";

import dynamic from "next/dynamic";
import { useSyncExternalStore } from "react";

import type { RadarEngine } from "@/lib/radar";

/** Radar diameter below and from the lg breakpoint; the box adds 48px label room on each side. */
const SMALL = 232;
const LARGE = 340;
const WIDE = "(min-width: 1024px)";

const Canvas = dynamic(() => import("./ui/scan-radar"), { ssr: false });

function subscribe(onChange: () => void) {
  const mq = matchMedia(WIDE);
  mq.addEventListener("change", onChange);
  return () => mq.removeEventListener("change", onChange);
}

/**
 * Landing hero radar with demo data (specs/web-design T8, REQ-17). The box is sized in CSS, so
 * nothing shifts when the canvas chunk arrives after first paint; the label sits on the box.
 */
export function HeroRadar({ engines, label }: { engines: RadarEngine[]; label: string }) {
  const wide = useSyncExternalStore(subscribe, () => matchMedia(WIDE).matches, () => false);
  return (
    <div role="img" aria-label={label} className="h-[232px] w-[328px] lg:h-[340px] lg:w-[436px]">
      <Canvas engines={engines} active size={wide ? LARGE : SMALL} />
    </div>
  );
}
