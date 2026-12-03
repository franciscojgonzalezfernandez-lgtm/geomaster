import { describe, expect, it } from "vitest";

import {
  acceptProblem,
  cleanSuggestions,
  groupDrafts,
  selectedPayload,
  suggestionProblem,
  toDrafts,
  type Suggestion,
} from "@/lib/prompt-suggestions";

const suggestions: Suggestion[] = [
  { locale: "en", topic: "pricing", text: "How much is a snowboard lesson in Flumserberg?" },
  { locale: "de", topic: "reviews", text: "Beste Snowboardschule Flumserberg?" },
  { locale: "de", topic: "pricing", text: "Was kostet ein Snowboardkurs?" },
  { locale: "de", topic: "reviews", text: "Erfahrungen mit Snowboardschulen im Heidiland?" },
];

describe("prompt suggestions (onboarding-agent REQ-16)", () => {
  it("groups drafts by project language, then topic in display order", () => {
    const groups = groupDrafts(toDrafts(suggestions), ["de", "en", "fr"]);
    expect(groups.map((g) => g.locale)).toEqual(["de", "en"]);
    expect(groups[0].topics.map((t) => [t.topic, t.drafts.length])).toEqual([
      ["reviews", 2],
      ["pricing", 1],
    ]);
  });

  it("starts with every draft selected and sends only ticked, edited, non-empty texts", () => {
    const drafts = toDrafts(suggestions);
    expect(drafts.every((d) => d.selected)).toBe(true);
    drafts[0].selected = false;
    drafts[1].text = "  Beste Snowboardschule Flumserberg für Kinder?  ";
    drafts[2].text = "   ";
    expect(selectedPayload(drafts)).toEqual([
      { locale: "de", topic: "reviews", text: "Beste Snowboardschule Flumserberg für Kinder?" },
      { locale: "de", topic: "reviews", text: "Erfahrungen mit Snowboardschulen im Heidiland?" },
    ]);
  });

  it("keeps only well-formed items from core", () => {
    expect(
      cleanSuggestions([
        { locale: "de", topic: "how_to", text: " Wie lerne ich Snowboarden? " },
        { locale: "de", topic: "gossip", text: "x" },
        { locale: "de", topic: "pricing", text: "" },
        { topic: "pricing", text: "no locale" },
      ]),
    ).toEqual([{ locale: "de", topic: "how_to", text: "Wie lerne ich Snowboarden?" }]);
  });
});

describe("core problems → localized errors (REQ-17)", () => {
  it("maps the plan limit with the allowed count", () => {
    expect(suggestionProblem({ status: 422, limit: "prompts", allowed: 100 })).toEqual({ error: "promptsLimit", allowed: 100 });
    expect(acceptProblem({ properties: { limit: "prompts", allowed: 12 } })).toEqual({ error: "promptsLimit", allowed: 12 });
  });

  it("maps 503 suggestions_unavailable and invalid fields", () => {
    expect(suggestionProblem({ status: 503, reason: "suggestions_unavailable" })).toEqual({ error: "unavailable" });
    expect(acceptProblem({ field: "text" })).toEqual({ error: "invalid" });
  });

  it("falls back to generic", () => {
    expect(suggestionProblem(undefined)).toEqual({ error: "generic" });
    expect(acceptProblem("oops")).toEqual({ error: "generic" });
  });
});
