/**
 * Wraps Gemini's search entry point HTML in a minimal document for a sandboxed iframe
 * (specs/web-design REQ-11). The content itself is passed through unchanged, as Google requires;
 * only the frame around it is ours: no margin, transparent ground, links open in a new tab.
 */
export function suggestionsDocument(html: string): string {
  return [
    "<!doctype html>",
    '<html><head><meta charset="utf-8"><base target="_blank">',
    // Both schemes, so the frame stays transparent instead of painting an opaque backdrop when
    // its scheme differs from the page's.
    '<meta name="color-scheme" content="light dark">',
    "<style>html,body{margin:0;background:transparent}</style>",
    `</head><body>${html}</body></html>`,
  ].join("");
}
