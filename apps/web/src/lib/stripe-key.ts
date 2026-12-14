/**
 * Keeps test and live payments apart (specs/billing REQ-27): Vercel production takes only a live
 * key, everything else (local, CI, previews) takes only a test key. A test key in production would
 * give paid plans to anyone with Stripe's public test card; a live key elsewhere would charge real
 * cards while testing.
 */
export function stripeKeyProblem(key: string | undefined, vercelEnv: string | undefined): string | null {
  if (!key) return "STRIPE_SECRET_KEY is not set";
  const wanted = vercelEnv === "production" ? "live" : "test";
  if (new RegExp(`^(sk|rk)_${wanted}_`).test(key)) return null;
  return `STRIPE_SECRET_KEY must be a ${wanted}-mode key in this environment`;
}
