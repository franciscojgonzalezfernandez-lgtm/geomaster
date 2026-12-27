import { createTranslator } from "next-intl";
import { describe, expect, it } from "vitest";

import { loadMessages } from "@/i18n/messages";
import { routing } from "@/i18n/routing";

type Tree = { [key: string]: string | Tree };

const keys = (tree: Tree, prefix = ""): string[] =>
  Object.entries(tree).flatMap(([k, v]) => (typeof v === "string" ? [prefix + k] : keys(v, `${prefix}${k}.`)));

// Sample values for every ICU argument used in the messages.
const ARGS = { count: 2, used: 1, allowed: 2, max: 1, plan: "Pro", email: "a@b.ch", date: "1.1.2027", done: 3, total: 12, failed: 1, engine: "ChatGPT", text: "Best school?", low: 16, high: 25, hits: 25, min: 30, pct: 35, passed: 9, progress: "3 of 12 answers", answers: 120, scans: 4, from: "geo-1-noT", to: "geo-1", brand: "Ride", category: "Snowboard school", location: "Flumserberg", selected: 4, created: 3, skipped: 1, weight: "35%", positive: 3, neutral: 1, negative: 0, position: "1.4", cited: 3, topic: "How-to guides", competitor: "Heroes", domain: "guide.ch", country: "Switzerland", question: "Q?", brands: "A, B", level: "high", language: "German", shown: 3, title: "What is GEO?", tool: "Otterly.AI", price: "CHF 59", months: 6, percent: 40, amount: "CHF 35.40", minutes: 90, alias: "ride.ch", limit: 30, engines: 3, languages: 2, current: "Pro", next: "Starter", names: "Gemini and Claude", row: 1, remaining: 42, perMonth: 50, version: 2, number: 3, score: 72, change: "+3.2", bots: "GPTBot", types: "LocalBusiness", words: 90, target: "CHF 0.05", n: (c: unknown) => String(c) };

describe("UI strings (NFR-08: EN, DE, FR, ES)", () => {
  it("has identical keys in every locale", async () => {
    const reference = keys((await loadMessages("en")) as unknown as Tree).sort();
    for (const locale of routing.locales) {
      expect(keys((await loadMessages(locale)) as unknown as Tree).sort(), locale).toEqual(reference);
    }
  });

  it("formats every message without ICU errors or empty strings", async () => {
    for (const locale of routing.locales) {
      const messages = await loadMessages(locale);
      const errors: string[] = [];
      const t = createTranslator({ locale, messages, onError: (e) => errors.push(e.message) });
      for (const key of keys(messages as unknown as Tree)) {
        // @ts-expect-error -- keys are computed at runtime from the same messages
        const out: string = t(key, ARGS);
        expect(out.trim(), `${locale}:${key}`).not.toBe("");
      }
      expect(errors, locale).toEqual([]);
    }
  });
});
