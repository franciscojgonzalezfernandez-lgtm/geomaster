"use client";

import { useEffect, useState } from "react";

import { nextHeaderScroll, type HeaderScroll } from "@/lib/header-scroll";

/**
 * Sticky public header that leaves going down and returns going up (REQ-19). It always shows while it
 * holds keyboard focus, and never leaves under reduced motion.
 */
export function HideOnScroll({ children }: { children: React.ReactNode }) {
  const [hidden, setHidden] = useState(false);

  useEffect(() => {
    const maxY = () => document.documentElement.scrollHeight - window.innerHeight;
    let state: HeaderScroll = { y: window.scrollY, hidden: false };
    const onScroll = () => {
      state = nextHeaderScroll(state, window.scrollY, maxY());
      setHidden(state.hidden);
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  return (
    <header
      data-hidden={hidden || undefined}
      className="sticky top-0 z-20 border-b border-line bg-bg motion-safe:transition-transform motion-safe:duration-(--gm-dur-mid) motion-safe:ease-out-expo motion-safe:data-hidden:not-has-focus-visible:-translate-y-full"
    >
      {children}
    </header>
  );
}
