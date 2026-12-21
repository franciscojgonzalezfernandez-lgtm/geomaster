import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

import { signIn, uniqueEmail } from "./auth";

// Runs after the other specs' sign-ins: waiting out the sign-in rate limit can take most of a minute.
test.describe.configure({ timeout: 120_000 });

/** Listed in OPS_EMAILS of the CI smoke job. */
const OPS_EMAIL = "e2e-ops@example.com";

async function checkA11y(page: Page) {
  for (const scheme of ["light", "dark"] as const) {
    await page.emulateMedia({ colorScheme: scheme });
    await page.evaluate(() => Promise.all(document.getAnimations().map((x) => x.finished.catch(() => undefined))));
    const result = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
    const serious = result.violations
      .filter((v) => v.impact === "serious" || v.impact === "critical")
      .map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(" ")).join(", ")}`);
    expect(serious, `axe (${scheme})`).toEqual([]);
  }
}

test("an operator sees the month's costs (budget-guard-backoffice T3)", async ({ page }) => {
  await signIn(page, "en", OPS_EMAIL);
  const response = await page.goto("/en/ops/costs?month=2026-11");
  expect(response?.status()).toBe(200);
  await expect(page.getByRole("heading", { level: 1 })).toContainText("Costs · November 2026");
  await expect(page.getByText("Cost per answer", { exact: true }).first()).toBeVisible();
  await expect(page.getByRole("table", { name: "By provider" })).toBeVisible();
  await expect(page.getByRole("table", { name: "Top accounts" })).toBeVisible();
  await expect(page.getByText("Guard level")).toBeVisible();
  await page.getByRole("link", { name: "Next month" }).click();
  await expect(page).toHaveURL(/month=2026-12/);
  await checkA11y(page);
});

test("anyone else gets the not-found page (budget-guard-backoffice REQ-12)", async ({ page }) => {
  await signIn(page, "en", uniqueEmail("not-ops"));
  // Streamed under cacheComponents, so the HTTP status is already 200; the content is Next's 404.
  await page.goto("/en/ops/costs");
  await expect(page.getByRole("heading", { name: "This page could not be found." })).toBeVisible();
  await expect(page.getByText("Cost per answer")).toHaveCount(0);
});
