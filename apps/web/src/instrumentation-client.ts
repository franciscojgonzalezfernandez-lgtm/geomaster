/**
 * Browser error reporting to Sentry (ADR-0012). Loaded lazily and only when NEXT_PUBLIC_SENTRY_DSN is
 * set, so the SDK stays out of the critical bundle (Lighthouse ≥ 90, NFR-09). Errors only: no tracing,
 * no session replay, no PII.
 */
const dsn = process.env.NEXT_PUBLIC_SENTRY_DSN;

if (dsn) {
  void import("@sentry/nextjs").then((Sentry) => {
    Sentry.init({
      dsn,
      environment: process.env.NEXT_PUBLIC_VERCEL_ENV ?? process.env.NODE_ENV,
      tracesSampleRate: 0,
    });
  });
}
