import { expect, test } from "@playwright/test";

const LOCALES = ["en", "de", "fr", "es"] as const;
const CORE_HEALTH = process.env.CORE_HEALTH_URL ?? "https://geomaster-core.fly.dev/actuator/health";

// Auth needs the database: a 500 here means every signed-in page is broken.
test("auth API answers (database reachable)", async ({ request }) => {
  const session = await request.get("/api/auth/get-session");
  expect(session.status(), "GET /api/auth/get-session").toBe(200);
  const jwks = await request.get("/api/auth/jwks");
  expect(jwks.status(), "GET /api/auth/jwks").toBe(200);
  const body = (await jwks.json()) as { keys?: unknown[] };
  expect(body.keys?.length ?? 0, "JWKS keys (core verifies service tokens with them)").toBeGreaterThan(0);
});

// Core may be booting after a stop (~30 s): poll before failing.
test("core health is UP", async ({ request }) => {
  await expect
    .poll(async () => (await request.get(CORE_HEALTH, { timeout: 15_000 }).catch(() => null))?.status() ?? 0, {
      message: CORE_HEALTH,
      timeout: 75_000,
      intervals: [5_000],
    })
    .toBe(200);
});

// A 200 is not enough: the page once rendered "This page couldn't load" after a client error.
for (const locale of LOCALES) {
  test(`sign-in page renders in a real browser (${locale})`, async ({ page }) => {
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    const response = await page.goto(`/${locale}/signin`);
    expect(response?.status()).toBe(200);
    await expect(page.locator("html")).toHaveAttribute("lang", locale);
    await expect(page.locator('form button[type="submit"]')).toBeVisible();
    await expect(page.locator('input[type="email"]')).toBeVisible();
    expect(errors, "uncaught page errors").toEqual([]);
  });
}
