import { describe, expect, it } from "vitest";

import { auditRefusal, checkDetail, isAuditCheck, outcomeTone, technicalCheck } from "@/lib/audit";

describe("web audit helpers (web-audit T6)", () => {
  it("knows the six checks and finds the one a technical recommendation is about", () => {
    expect(isAuditCheck("ai_bots")).toBe(true);
    expect(isAuditCheck("lighthouse")).toBe(false);
    expect(technicalCheck("technical", { check: "llms_txt" })).toBe("llms_txt");
    expect(technicalCheck("technical", { check: "unknown" })).toBeNull();
    expect(technicalCheck("create_faq", { check: "llms_txt" })).toBeNull();
  });

  it("tones outcomes by meaning", () => {
    expect(outcomeTone("pass")).toBe("good");
    expect(outcomeTone("partial")).toBe("warn");
    expect(outcomeTone("fail")).toBe("bad");
    expect(outcomeTone("not_applicable")).toBe("neutral");
  });

  it("explains each check from its evidence", () => {
    expect(checkDetail({ id: "ai_bots", outcome: "partial", evidence: { blocked: ["GPTBot", "ClaudeBot"] } })).toEqual({
      key: "ai_bots.blocked",
      values: { bots: "GPTBot, ClaudeBot" },
    });
    expect(checkDetail({ id: "ai_bots", outcome: "pass", evidence: { blocked: [] } })).toEqual({ key: "ai_bots.ok" });
    expect(checkDetail({ id: "llms_txt", outcome: "fail", evidence: { status: 200, problem: "html_page" } })).toEqual({ key: "llms_txt.html" });
    expect(checkDetail({ id: "llms_txt", outcome: "fail", evidence: { status: 404 } })).toEqual({ key: "llms_txt.missing" });
    expect(checkDetail({ id: "structured_data", outcome: "partial", evidence: { types: ["BreadcrumbList"] } })).toEqual({
      key: "structured_data.partial",
      values: { types: "BreadcrumbList" },
    });
    expect(checkDetail({ id: "structured_data", outcome: "fail", evidence: { invalid: 1, types: [] } })).toEqual({ key: "structured_data.invalid" });
    expect(checkDetail({ id: "content_without_js", outcome: "partial", evidence: { words: 90, minWords: 150 } })).toEqual({
      key: "content_without_js.words",
      values: { words: 90, min: 150 },
    });
    expect(checkDetail({ id: "hreflang", outcome: "partial", evidence: { missing: ["fr"] } }, (c) => ({ fr: "French" })[c] ?? c)).toEqual({
      key: "hreflang.missing",
      values: { languages: "French" },
    });
    expect(checkDetail({ id: "hreflang", outcome: "not_applicable", evidence: {} })).toEqual({ key: "hreflang.single" });
  });

  it("maps refused re-runs", () => {
    expect(auditRefusal(409, { reason: "already_active" })).toBe("already_active");
    expect(auditRefusal(429, { reason: "too_soon" })).toBe("too_soon");
    expect(auditRefusal(500, undefined)).toBe("generic");
  });
});
