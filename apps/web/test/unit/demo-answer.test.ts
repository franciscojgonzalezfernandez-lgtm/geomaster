import { describe, expect, it } from "vitest";

import { parseDemoAnswer } from "@/lib/demo-answer";

describe("parseDemoAnswer", () => {
  it("splits text, brand and rival mentions into words", () => {
    expect(parseDemoAnswer("Try [Ride Flumserberg], or ((Alpin Academy)).")).toEqual([
      { kind: "text", words: ["Try"] },
      { kind: "brand", words: ["Ride", "Flumserberg"] },
      { kind: "text", words: [",", "or"] },
      { kind: "rival", words: ["Alpin", "Academy"] },
      { kind: "text", words: ["."] },
    ]);
  });

  it("keeps plain answers whole", () => {
    expect(parseDemoAnswer("No brand here")).toEqual([{ kind: "text", words: ["No", "brand", "here"] }]);
  });
});
