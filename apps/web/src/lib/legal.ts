/** Legal pages (specs/billing T9, REQ-25). Bodies live in `content/legal/<locale>/<page>.mdx`. */
export const LEGAL_PAGES = ["terms", "privacy", "impressum", "cancellation"] as const;
export type LegalPage = (typeof LEGAL_PAGES)[number];

/** Date of the last change to the legal texts (ISO). Bump it with every edit. */
export const LEGAL_UPDATED = "2026-12-07";

export const isLegalPage = (value: string): value is LegalPage => (LEGAL_PAGES as readonly string[]).includes(value);
