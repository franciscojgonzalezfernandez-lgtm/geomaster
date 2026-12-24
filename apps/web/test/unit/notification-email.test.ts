import { describe, expect, it } from "vitest";

import { scanEmail, scoreChange, weeklyEmail, type ScanEmailFacts, type StoredScore } from "@/lib/notification-email";

const score = (value: number, over: Partial<StoredScore> = {}): StoredScore => ({ value, low: value - 7, high: value + 7, n: 90, formula: "geo-1", ...over });
const facts = (over: Partial<ScanEmailFacts> = {}): ScanEmailFacts => ({
  kind: "scan_finished",
  domain: "ride.ch",
  url: "https://geo-masterizer.com/en/projects/p1",
  unsubscribeUrl: "https://geo-masterizer.com/en/unsubscribe?token=t1",
  planId: "pro",
  score: score(48.24),
  previous: score(45.01),
  newRecommendations: 2,
  ...over,
});
const LOCALES = ["en", "de", "fr", "es"] as const;

describe("scan emails (specs/notifications T2)", () => {
  it("says the score, its range, the change and what is new, in four languages", async () => {
    const subjects = new Set<string>();
    for (const locale of LOCALES) {
      const mail = await scanEmail(facts(), locale);
      subjects.add(mail.subject);
      const n = (x: string) => (locale === "en" ? x : x.replace(".", ","));
      for (const part of [mail.html, mail.text]) {
        for (const expected of ["ride.ch", n("48.2"), n("41.2"), n("55.2"), n("+3.2"), "/projects/p1", "/unsubscribe?token=t1"]) expect(part, locale).toContain(expected);
      }
      expect(mail.html).toContain(`lang="${locale}"`);
    }
    expect(subjects.size).toBe(4);
  });

  it("leaves the change out without history, a comparable score or a previous scan (REQ-3)", async () => {
    expect(scoreChange(facts())).toBe(3.2);
    expect(scoreChange(facts({ planId: "free" }))).toBeNull();
    expect(scoreChange(facts({ previous: null }))).toBeNull();
    expect(scoreChange(facts({ previous: score(45, { formula: "geo-1-noT" }) }))).toBeNull();
    expect(scoreChange(facts({ previous: score(45, { n: 29 }) }))).toBeNull();
    expect((await scanEmail(facts({ planId: "free" }), "en")).text).not.toContain("previous scan");
    expect((await scanEmail(facts({ previous: score(48.2) }), "en")).text).toContain("No change since the previous scan");
  });

  it("says there is too little data instead of a number (REQ-2)", async () => {
    const mail = await scanEmail(facts({ score: score(48, { n: 24 }) }), "en");
    expect(mail.subject).toBe("New scan for ride.ch");
    expect(mail.text).toContain("from 30 answers");
    expect(mail.text).not.toContain("48");
  });

  it("counts only the recommendations the plan shows", async () => {
    expect((await scanEmail(facts({ planId: "free", newRecommendations: 12 }), "en")).text).toContain("3 new recommendations");
    expect((await scanEmail(facts({ newRecommendations: 0 }), "en")).text).toContain("No new recommendations");
  });

  it("explains a failed scan without a score", async () => {
    for (const locale of LOCALES) {
      const mail = await scanEmail(facts({ kind: "scan_failed", score: null, previous: null }), locale);
      expect(mail.subject).toContain("ride.ch");
      expect(mail.text).not.toContain("GEO Score");
      expect(mail.html).toContain("/unsubscribe?token=t1");
    }
  });
});

describe("weekly summary (specs/notifications T5)", () => {
  const project = (domain: string, over = {}) => ({ domain, url: `https://geo-masterizer.com/en/projects/${domain}`, score: score(48.24), previous: score(45.01), fresh: true, ...over });
  const weekly = (projects: ReturnType<typeof project>[], locale: (typeof LOCALES)[number] = "en") =>
    weeklyEmail({ planId: "pro", projects, url: "https://geo-masterizer.com/en/projects", unsubscribeUrl: "https://geo-masterizer.com/en/unsubscribe?token=t1&kind=weekly" }, locale);

  it("lists every project with its score, range and change, in four languages", async () => {
    const subjects = new Set<string>();
    for (const locale of LOCALES) {
      const mail = await weekly([project("a.ch"), project("b.ch", { score: score(30), previous: score(33) })], locale);
      subjects.add(mail.subject);
      for (const part of [mail.html, mail.text]) {
        for (const expected of ["a.ch", "b.ch", locale === "en" ? "48.2" : "48,2", locale === "en" ? "+3.2" : "+3,2", "-3"]) expect(part, locale).toContain(expected);
      }
      expect(mail.html).toContain("token=t1&amp;kind=weekly");
    }
    expect(subjects.size).toBe(4);
  });

  it("gives no old change as news and no number without enough data", async () => {
    const { text } = await weekly([project("old.ch", { fresh: false }), project("new.ch", { score: null, previous: null, fresh: false })]);
    expect(text).toContain("No new scan in the last 7 days.");
    expect(text).not.toContain("+3.2");
    expect(text).toContain("new.ch\nNot enough data");
  });
});
