"use client";

import { useState } from "react";

import { ui } from "@/components/ui/styles";

/** Copies this page's address (REQ-14). Where the browser refuses, the address bar still has it. */
export function CopyLink({ label, done }: { label: string; done: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <button
      type="button"
      className={ui.buttonSecondary}
      onClick={() =>
        void navigator.clipboard?.writeText(window.location.origin + window.location.pathname).then(
          () => setCopied(true),
          () => undefined,
        )
      }
    >
      <span aria-live="polite">{copied ? done : label}</span>
    </button>
  );
}
