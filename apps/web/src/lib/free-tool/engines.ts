/** Landings of the free tool (specs/free-tool REQ-1): the URL segment, core's engine id and the product name. */
export const CHECK_ENGINES = [
  { slug: "chatgpt", id: "openai", name: "ChatGPT" },
  { slug: "gemini", id: "gemini", name: "Gemini" },
  { slug: "claude", id: "claude", name: "Claude" },
] as const;

export type CheckEngine = (typeof CHECK_ENGINES)[number];

export const findCheckEngine = (slug: string): CheckEngine | undefined => CHECK_ENGINES.find((e) => e.slug === slug);

/** Markets a check can ask from (REQ-2); core accepts the same four. */
export const CHECK_COUNTRIES = ["CH", "DE", "AT", "ES"] as const;

/**
 * Whether the landings exist (REQ-13): switched on, with a widget key. Read at build time, because the
 * landings and the sitemap are prerendered; both values are inlined by Next.
 */
export function freeToolPublished(
  on: string | undefined = process.env.NEXT_PUBLIC_FREE_TOOL,
  siteKey: string | undefined = process.env.NEXT_PUBLIC_TURNSTILE_SITE_KEY,
): boolean {
  return on === "true" && Boolean(siteKey);
}
