import { expect, test } from "@playwright/test";

/** Public page motion (specs/web-design T10). The pricing page is long enough to scroll and has the FAQ. */
test.describe("public page motion", () => {
  test("header leaves going down, returns going up and on keyboard focus", async ({ page }) => {
    await page.goto("/en/pricing");
    const header = page.locator("header").first();
    await expect(header).toBeInViewport();

    // Retried: scrolling before hydration has no listener yet.
    await expect(async () => {
      await page.mouse.wheel(0, 300);
      await expect(header).not.toBeInViewport({ timeout: 1000 });
    }).toPass();
    await page.mouse.wheel(0, -100);
    await expect(header).toBeInViewport();

    await page.mouse.wheel(0, 200);
    await expect(header).not.toBeInViewport();
    await header.getByRole("link", { name: "GEOMASTER" }).focus();
    await page.keyboard.press("Tab");
    await expect(header).toBeInViewport();
  });

  test("header stays under reduced motion", async ({ page }) => {
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.goto("/en/pricing");
    const header = page.locator("header").first();
    await expect(async () => {
      await page.mouse.wheel(0, 300);
      await expect(header).toHaveAttribute("data-hidden", "true", { timeout: 1000 });
    }).toPass();
    await expect(header).toBeInViewport({ ratio: 1 });
  });

  test("FAQ answers open and close from the keyboard", async ({ page }) => {
    await page.goto("/en/pricing");
    const item = page.locator("details.disclosure").first();
    const answer = item.locator("> div");
    await expect(answer).not.toBeVisible();
    await item.locator("summary").focus();
    await page.keyboard.press("Enter");
    await expect(answer).toBeVisible();
    await page.keyboard.press("Enter");
    await expect(answer).not.toBeVisible();
  });
});
