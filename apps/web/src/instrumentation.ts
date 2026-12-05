import type { Instrumentation } from "next";

/**
 * Server-side error reporting to Sentry (ADR-0012). Off unless SENTRY_DSN is set, so local runs,
 * tests and previews without the secret send nothing. Errors only: tracing stays with OpenTelemetry.
 */
const dsn = process.env.SENTRY_DSN;

export async function register() {
  if (!dsn || (process.env.NEXT_RUNTIME !== "nodejs" && process.env.NEXT_RUNTIME !== "edge")) return;
  const Sentry = await import("@sentry/nextjs");
  Sentry.init({
    dsn,
    environment: process.env.VERCEL_ENV ?? process.env.NODE_ENV,
    tracesSampleRate: 0,
  });
}

export const onRequestError: Instrumentation.onRequestError = async (...args) => {
  if (!dsn) return;
  const Sentry = await import("@sentry/nextjs");
  Sentry.captureRequestError(...args);
};
