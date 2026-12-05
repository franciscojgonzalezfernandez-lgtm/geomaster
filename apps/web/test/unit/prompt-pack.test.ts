import { describe, expect, it } from "vitest";

import { packProblem, packView, type PromptPack } from "@/lib/prompt-pack";

const base: PromptPack = { id: "p", status: "done", promptsCreated: 12, scanId: "s", createdAt: "2026-12-05T15:00:00Z" };

describe("prompt pack view (onboarding-agent REQ-26, REQ-27)", () => {
  it("shows nothing before the first pack and progress while one runs", () => {
    expect(packView(null)).toEqual({ state: "none" });
    expect(packView({ ...base, status: "running", scanId: undefined })).toEqual({ state: "running" });
  });

  it("reports prompts added and the scan started", () => {
    expect(packView(base)).toEqual({ state: "finished", ok: true, created: 12, scanStarted: true, problem: null });
  });

  it("maps every error code to a localized message key", () => {
    expect(packProblem("prompts_limit")).toEqual({ ns: "errors", key: "promptsLimit" });
    expect(packProblem("suggestions_unavailable")).toEqual({ ns: "errors", key: "unavailable" });
    expect(packProblem("interrupted")).toEqual({ ns: "errors", key: "interrupted" });
    expect(packProblem("scan_frequency")).toEqual({ ns: "refusals", key: "frequency" });
    expect(packProblem("scan_something_new")).toEqual({ ns: "refusals", key: "generic" });
    expect(packProblem("error")).toEqual({ ns: "errors", key: "generic" });
    expect(packView({ ...base, status: "failed", promptsCreated: 0, scanId: undefined, error: "suggestions_unavailable" }))
      .toEqual({ state: "finished", ok: false, created: 0, scanStarted: false, problem: { ns: "errors", key: "unavailable" } });
  });
});
