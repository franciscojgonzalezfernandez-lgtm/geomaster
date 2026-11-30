import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

/** specs/web-design REQ-3: text and data colours keep WCAG 2.1 AA contrast in both themes. */
const css = readFileSync(fileURLToPath(new URL("../../../../packages/ui/tokens.css", import.meta.url)), "utf8");

function block(selector: string): Record<string, string> {
  const start = css.indexOf(`${selector} {`);
  if (start < 0) throw new Error(`missing block ${selector}`);
  const body = css.slice(start, css.indexOf("}", start));
  return Object.fromEntries([...body.matchAll(/--gm-([\w-]+):\s*([^;]+);/g)].map((m) => [m[1], m[2].trim()]));
}

const light = block(":root");
const dark = block(':root[data-theme="dark"]');
const mediaDark = block(':root:not([data-theme="light"])');

function luminance(hex: string): number {
  const n = hex.replace("#", "");
  const [r, g, b] = [0, 2, 4].map((i) => parseInt(n.slice(i, i + 2), 16) / 255);
  const lin = (c: number) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
  return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
}

function contrast(a: string, b: string): number {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

const TEXT = ["fg", "fg-2", "fg-3", "you", "rival-1", "rival-2", "rival-3", "good", "warn", "bad"];
const MARKS = ["neutral"];
const GROUNDS = ["bg", "panel", "panel-2"];

describe("design tokens (specs/web-design REQ-3)", () => {
  it("keeps both dark blocks identical", () => {
    expect(mediaDark).toEqual(dark);
  });

  for (const [name, theme] of [
    ["light", light],
    ["dark", { ...light, ...dark }],
  ] as const) {
    it(`${name}: text tokens reach 4.5:1 on every surface`, () => {
      for (const fg of TEXT) {
        for (const ground of GROUNDS) {
          expect(contrast(theme[fg], theme[ground]), `${fg} on ${ground}`).toBeGreaterThanOrEqual(4.5);
        }
      }
    });

    it(`${name}: mark tokens reach 3:1 on every surface`, () => {
      for (const fg of MARKS) {
        for (const ground of GROUNDS) {
          expect(contrast(theme[fg], theme[ground]), `${fg} on ${ground}`).toBeGreaterThanOrEqual(3);
        }
      }
    });

    it(`${name}: ink on the "you" colour reaches 4.5:1`, () => {
      expect(contrast(theme["you-ink"], theme.you)).toBeGreaterThanOrEqual(4.5);
    });
  }
});
