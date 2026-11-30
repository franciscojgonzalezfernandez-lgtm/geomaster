import { describe, expect, it } from "vitest";

import { suggestionsDocument } from "@/lib/search-suggestions";

describe("suggestionsDocument (specs/web-design REQ-11)", () => {
  const html = '<style>.chip{color:red}</style><div class="container"><a class="chip" href="https://www.google.com/search?q=snowboard">snowboard</a></div>';

  it("passes Google's content through unchanged", () => {
    expect(suggestionsDocument(html)).toContain(html);
  });

  it("opens links in a new tab", () => {
    expect(suggestionsDocument(html)).toContain('<base target="_blank">');
  });
});
