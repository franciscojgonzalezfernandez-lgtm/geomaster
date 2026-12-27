import { describe, expect, it, vi } from "vitest";

vi.mock("@/lib/db", () => ({ db: { query: vi.fn() } }));
vi.mock("@/lib/core", () => ({ coreForFreeTool: vi.fn() }));

import type { FreeCheck } from "@/lib/free-tool/check";
import { checkResultEmail, waitForCheck } from "@/lib/free-tool/result-email";

const ID = "f5e4a804-4a58-4298-970a-de96a417413e";
const check = (over: Partial<FreeCheck> = {}): FreeCheck =>
  ({
    id: ID,
    domain: "ride.ch",
    engine: "gemini",
    locale: "en",
    country: "CH",
    status: "done",
    brand: "Ride <b>",
    question: "Best school?",
    answer: { text: "LITERAL ANSWER", citations: [], searchSuggestionsHtml: "<i>s</i>" },
    brands: [
      { name: "Rival", position: 1, own: false },
      { name: "Ride <b>", position: 2, own: true },
    ],
    createdAt: "2026-12-27T00:00:00Z",
    ...over,
  }) as FreeCheck;

describe("free-check result email (free-tool REQ-15)", () => {
  it.each([
    ["en", "Gemini names"],
    ["de", "Gemini nennt"],
    ["fr", "Gemini cite"],
    ["es", "Gemini nombra a"],
  ] as const)("gives the verdict, the question, the brands and the link in %s", async (locale, verdict) => {
    const m = await checkResultEmail(check(), { locale, checkId: ID }, "https://geo-masterizer.com");
    expect(m.subject).toContain("ride.ch");
    for (const part of [verdict, "Best school?", "Rival, Ride <b>", `https://geo-masterizer.com/${locale}/check/result/${ID}`]) expect(m.text).toContain(part);
    expect(m.html).toContain("Ride &lt;b&gt;");
    expect(m.html).not.toContain("Ride <b>");
    // Gemini answers may only be shown with Google's suggestions: the page does that.
    expect(m.text + m.html).not.toContain("LITERAL ANSWER");
  });

  it("says so when the brand is not named, also when no brand is", async () => {
    const m = await checkResultEmail(check({ brands: [] }), { locale: "en", checkId: ID }, "https://x.ch");
    expect(m.text).toContain("does not name Ride");
    expect(m.text).not.toContain("Brands in the answer");
  });
});

describe("waiting for the check", () => {
  const run = (states: (FreeCheck | "missing" | "error")[]) => {
    let time = 0;
    const load = vi.fn(async () => (states.length > 1 ? states.shift()! : states[0]!));
    const result = waitForCheck(ID, { load, now: () => time, sleep: async (ms) => void (time += ms) });
    return { load, result };
  };

  it("returns the check when it is done, past a passing error", async () => {
    const { load, result } = run([check({ status: "running" }), "error", check()]);
    expect((await result)?.status).toBe("done");
    expect(load).toHaveBeenCalledTimes(3);
  });

  it("gives up on a failed or missing check at once, and on a stuck one after two minutes", async () => {
    for (const end of [check({ status: "failed" }), "missing"] as const) {
      const { load, result } = run([end]);
      expect(await result).toBeNull();
      expect(load).toHaveBeenCalledTimes(1);
    }
    const stuck = run([check({ status: "running" })]);
    expect(await stuck.result).toBeNull();
    expect(stuck.load).toHaveBeenCalledTimes(25);
  });
});
