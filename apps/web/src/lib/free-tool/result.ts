import type { components } from "@geomaster/api-contract";

type FreeCheck = components["schemas"]["FreeCheck"];

export const isCheckId = (id: string): boolean => /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(id);

export type StepState = "done" | "now" | "next";

/** Where an unfinished check is (REQ-8): core fills in the question before it asks the engine. */
export function progress(check: Pick<FreeCheck, "question">): { step: "question" | "ask" | "answer"; state: StepState }[] {
  const asked = Boolean(check.question);
  return [
    { step: "question", state: asked ? "done" : "now" },
    { step: "ask", state: asked ? "now" : "next" },
    { step: "answer", state: "next" },
  ];
}

export type Verdict = { brand: string; position: number | null; total: number };

/** Whether the answer names the visitor's brand, and where (REQ-6). */
export function verdict(check: Pick<FreeCheck, "brand" | "brands" | "domain">): Verdict {
  const brands = check.brands ?? [];
  const own = brands.find((b) => b.own);
  return { brand: check.brand || check.domain || "", position: own?.position ?? null, total: brands.length };
}

export type FailureKind = "site" | "engine" | "timeout" | "internal";

/** Core's reasons as the four things worth telling a visitor apart. */
export function failureKind(reason: string | null | undefined): FailureKind {
  switch (reason) {
    case "unknown_business":
    case "question_failed":
      return "site";
    case "engine_failed":
      return "engine";
    case "timeout":
      return "timeout";
    default:
      return "internal";
  }
}

/** Cited pages, one per address, only with links a browser can open safely. */
export function sources(check: Pick<FreeCheck, "answer">): { url: string; label: string; domain: string }[] {
  const seen = new Set<string>();
  return (check.answer?.citations ?? []).flatMap((c) => {
    if (!c.url || !/^https?:\/\//i.test(c.url) || seen.has(c.url)) return [];
    seen.add(c.url);
    return [{ url: c.url, label: c.title || c.domain || c.url, domain: c.domain ?? "" }];
  });
}
