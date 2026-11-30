import { runInNewContext } from "node:vm";

import { describe, expect, it } from "vitest";

import { themeInitScript, THEME_STORAGE_KEY } from "@/lib/theme";

/** Runs the head script against a fake document/localStorage (specs/web-design REQ-2). */
function run(stored: string | null, storageThrows = false) {
  const attrs: Record<string, string> = {};
  const context = {
    localStorage: {
      getItem: (key: string) => {
        if (storageThrows) throw new Error("blocked");
        return key === THEME_STORAGE_KEY ? stored : null;
      },
    },
    document: { documentElement: { setAttribute: (k: string, v: string) => (attrs[k] = v) } },
  };
  runInNewContext(themeInitScript, context);
  return attrs["data-theme"];
}

describe("theme init script (REQ-2)", () => {
  it("applies a stored light or dark choice", () => {
    expect(run("dark")).toBe("dark");
    expect(run("light")).toBe("light");
  });

  it("leaves the system theme when nothing valid is stored", () => {
    expect(run(null)).toBeUndefined();
    expect(run("purple")).toBeUndefined();
  });

  it("never throws when storage is blocked", () => {
    expect(run("dark", true)).toBeUndefined();
  });
});
