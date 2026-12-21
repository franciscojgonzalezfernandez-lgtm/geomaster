import { expect, test } from "@playwright/test";

// The sign-in page hydrates without errors in every locale. CI starts web with Google keys at runtime
// only, as Vercel does: a build-time read of them once made the server HTML and the client disagree
// (React #418) on every visit (accounts-projects T19).
for (const locale of ["en", "de", "fr", "es"]) {
  test(`sign-in page hydrates cleanly (${locale})`, async ({ page }) => {
    const errors: string[] = [];
    page.on("pageerror", (e) => errors.push(e.message));
    await page.goto(`/${locale}/signin`, { waitUntil: "networkidle" });
    await expect(page.locator('input[type="email"]')).toBeVisible();
    expect(errors, "uncaught page errors").toEqual([]);
  });
}
