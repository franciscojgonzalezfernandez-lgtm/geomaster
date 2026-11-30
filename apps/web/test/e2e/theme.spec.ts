import { expect, test } from "@playwright/test";

// specs/web-design REQ-2: a stored theme survives a reload and is applied before hydration.
test("theme choice persists across reloads", async ({ page }) => {
  await page.emulateMedia({ colorScheme: "light" });
  await page.goto("/en");
  const html = page.locator("html");
  await expect(html).not.toHaveAttribute("data-theme");

  await page.getByRole("button", { name: "Dark theme" }).click();
  await expect(html).toHaveAttribute("data-theme", "dark");
  await expect(page.getByRole("button", { name: "Dark theme" })).toHaveAttribute("aria-pressed", "true");

  // The head script sets the attribute while the HTML is parsed, before React hydrates.
  await page.reload();
  await expect(html).toHaveAttribute("data-theme", "dark");

  await page.getByRole("button", { name: "Use system theme" }).click();
  await expect(html).not.toHaveAttribute("data-theme");
});
