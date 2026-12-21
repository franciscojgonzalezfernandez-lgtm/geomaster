import { defineConfig, devices } from "@playwright/test";

/**
 * Production smoke: read-only checks against the live site (PROD_URL, default geo-masterizer.com)
 * and core (CORE_HEALTH_URL). Run by .github/workflows/prod-smoke.yml after each production deploy
 * and every 3 hours, so a dead production fails a run and GitHub emails the owner.
 * Locally: `pnpm --filter @geomaster/web exec playwright test -c playwright.prod.config.ts`.
 */
export default defineConfig({
  testDir: "test/prod",
  timeout: 90_000,
  retries: 1,
  reporter: process.env.CI ? [["github"], ["list"]] : "list",
  use: {
    baseURL: process.env.PROD_URL ?? "https://geo-masterizer.com",
    trace: "retain-on-failure",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
