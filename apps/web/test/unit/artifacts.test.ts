import { describe, expect, it } from "vitest";

import {
  artifactProblem,
  artifactsEnabled,
  copyText,
  failureKey,
  groupSources,
  latestByType,
  parseEdit,
  prettyJsonLd,
  shown,
} from "@/lib/artifacts";

const LABELS = { audience: "For", intent: "Answers", messages: "Key messages", facts: "Facts", earn: "Earn" };

describe("artifact helpers (artifacts T8)", () => {
  it("is off unless ARTIFACTS_ENABLED is true", () => {
    expect(artifactsEnabled({})).toBe(false);
    expect(artifactsEnabled({ ARTIFACTS_ENABLED: "true" })).toBe(true);
  });

  it("shows the user's edit over the generated content", () => {
    expect(shown({ content: { a: 1 } })).toEqual({ a: 1 });
    expect(shown({ content: { a: 1 }, editedContent: { a: 2 } })).toEqual({ a: 2 });
  });

  it("copies a schema as a script block and an FAQ as text", () => {
    expect(copyText("schema", { jsonld: '{"@type":"FAQPage"}' }, LABELS)).toBe(
      '<script type="application/ld+json">\n{\n  "@type": "FAQPage"\n}\n</script>',
    );
    expect(copyText("faq", { items: [{ question: "Q1?", answer: "A1." }, { question: "Q2?", answer: "A2." }] }, LABELS)).toBe(
      "Q1?\nA1.\n\nQ2?\nA2.",
    );
    const brief = copyText(
      "brief",
      { title: "T", audience: "Parents", searchIntent: "Where?", keyMessages: [{ text: "M" }], outline: [{ heading: "H", points: [{ text: "P" }] }] },
      LABELS,
    );
    expect(brief).toBe("# T\n\nFor: Parents\n\nAnswers: Where?\n\n## Key messages\n- M\n\n## H\n- P");
  });

  it("keeps the newest version per type in offer order", () => {
    const items = [
      { id: "1", type: "schema" as const, version: 1 },
      { id: "2", type: "faq" as const, version: 1 },
      { id: "3", type: "faq" as const, version: 2 },
    ];
    expect(latestByType(items).map((a) => a.id)).toEqual(["3", "1"]);
  });

  it("maps core's refusals to messages", () => {
    expect(artifactProblem(403, { limit: "artifacts" })).toBe("limit");
    expect(artifactProblem(409, { reason: "already_generating" })).toBe("generating");
    expect(artifactProblem(409, { reason: "not_ready" })).toBe("notReady");
    expect(artifactProblem(422, { reason: "type_not_allowed" })).toBe("notAllowed");
    expect(artifactProblem(503, { reason: "budget_paused" })).toBe("paused");
    expect(artifactProblem(500)).toBe("generic");
    expect(failureKey("ungrounded")).toBe("ungrounded");
    expect(failureKey("max_attempts")).toBe("provider");
  });

  it("parses only JSON objects from the editor and pretty-prints JSON-LD", () => {
    expect(parseEdit('{"items":[]}')).toEqual({ items: [] });
    expect(parseEdit("[1]")).toBeNull();
    expect(parseEdit("{oops")).toBeNull();
    expect(prettyJsonLd("not json")).toBe("not json");
  });

  it("lists the client's own pages first, then cited pages, then answers", () => {
    const s = groupSources([{ id: "e1", kind: "answer" }, { id: "c2", kind: "cited" }, { id: "c1", kind: "own" }]);
    expect(s.map((x) => x.id)).toEqual(["c1", "c2", "e1"]);
  });
});
