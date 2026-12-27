import "server-only";

import { siteUrl } from "@/lib/site";

import { TURNSTILE_ACTION } from "./turnstile-action";

const SITEVERIFY = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

/** Cloudflare's published secret that accepts its test widget's token; for local runs and CI only. */
const TEST_SECRET = "1x0000000000000000000000000000000AA";

/**
 * Whether Cloudflare vouches for this submission (REQ-4). Anything else is a no: a missing key or token,
 * a token made for another action or site, a used token, or Cloudflare not answering.
 */
export async function verifyTurnstile(token: unknown, secret: string | undefined = process.env.TURNSTILE_SECRET_KEY): Promise<boolean> {
  if (!secret || typeof token !== "string" || token.length === 0 || token.length > 2048) return false;
  const testing = secret === TEST_SECRET;
  if (testing && process.env.VERCEL_ENV === "production") {
    console.error("[turnstile] the test secret is not allowed in production");
    return false;
  }
  try {
    const response = await fetch(SITEVERIFY, {
      method: "POST",
      body: new URLSearchParams({ secret, response: token }),
      signal: AbortSignal.timeout(10_000),
      cache: "no-store",
    });
    if (!response.ok) throw new Error(`siteverify ${response.status}`);
    const result = (await response.json()) as { success?: boolean; action?: string; hostname?: string; "error-codes"?: string[] };
    if (result.success !== true) {
      console.warn(`[turnstile] refused: ${(result["error-codes"] ?? []).join(", ")}`);
      return false;
    }
    // The test secret answers with a made-up action and hostname.
    return testing || (result.action === TURNSTILE_ACTION && result.hostname === new URL(siteUrl()).hostname);
  } catch (e) {
    console.error(`[turnstile] not verified: ${e instanceof Error ? e.message : String(e)}`);
    return false;
  }
}
