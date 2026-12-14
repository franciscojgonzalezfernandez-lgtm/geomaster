import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";

import { describe, expect, it } from "vitest";

import { CLIENT_NAMESPACES, type ClientScope } from "@/i18n/client-namespaces";

const SRC = join(__dirname, "../../src");
const APP = "app/[locale]/";

const clientFiles = (readdirSync(SRC, { recursive: true }) as string[])
  .filter((f) => f.endsWith(".tsx") || f.endsWith(".ts"))
  .map((f) => ({ file: relative(SRC, join(SRC, f)), code: readFileSync(join(SRC, f), "utf8") }))
  .filter(({ code }) => /^\s*["']use client["']/.test(code));

/** Route folder → scope of its ClientMessages; anything else only gets `shared`. */
const scopeOf = (file: string): ClientScope => {
  const folder = file.startsWith(APP) ? file.slice(APP.length).split("/")[0] : "";
  return folder === "projects" || folder === "settings" || folder === "signin" ? folder : "shared";
};

describe("strings sent to the browser (NFR-09)", () => {
  it("cover every namespace the client components use", () => {
    const missing: string[] = [];
    let found = 0;
    for (const { file, code } of clientFiles) {
      const allowed: string[] = [...CLIENT_NAMESPACES.shared, ...CLIENT_NAMESPACES[scopeOf(file)]];
      for (const [call, ns] of code.matchAll(/useTranslations\(\s*(?:["'`]([\w.]+)["'`])?\s*\)/g)) {
        found++;
        // Without a literal namespace the hook needs every string.
        if (!ns || !allowed.includes(ns.split(".")[0])) missing.push(`${file}: ${call}`);
      }
    }
    expect(found).toBeGreaterThan(10);
    expect(missing).toEqual([]);
  });
});
