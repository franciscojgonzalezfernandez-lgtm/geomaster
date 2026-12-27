import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

import { failFreeCheck, seedFreeCheck } from "./db";

async function expectAccessible(page: Page) {
  for (const colorScheme of ["light", "dark"] as const) {
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    // Colours fade between themes: measure the final ones.
    await page.evaluate(() => Promise.all(document.getAnimations().map((x) => x.finished.catch(() => undefined))));
    // The suggestions frame is Google's markup, shown as delivered.
    const axe = new AxeBuilder({ page }).exclude("iframe").withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]);
    expect((await axe.analyze()).violations, colorScheme).toEqual([]);
  }
}

test("a named brand: verdict, answer, sources, suggestions and sample note (free-tool REQ-6, REQ-7, REQ-14)", async ({ page, request }) => {
  await page.goto(`/en/check/result/${await seedFreeCheck("named")}`);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Gemini names Example School");
  await expect(page.getByText("In position 2 of 2")).toBeVisible();
  await expect(page.getByText("Which snowboard school near Zurich do you recommend?")).toBeVisible();
  await expect(page.locator("mark")).toHaveText(["Alpine Riders (other brand)", "Example School (your brand)"]);
  await expect(page.getByRole("link", { name: "Snowboard schools" })).toHaveAttribute("href", "https://guide.example/schools");
  await expect(page.locator("iframe[sandbox]")).toBeVisible();
  await expect(page.getByRole("heading", { name: "One question is a sample, not a measurement" })).toBeVisible();
  await expect(page.locator('meta[name="robots"]')).toHaveAttribute("content", /noindex/);
  const image = await page.locator('meta[property="og:image"]').first().getAttribute("content");
  const og = await request.get(new URL(image!).pathname + new URL(image!).search);
  expect(og.status()).toBe(200);
  expect(og.headers()["content-type"]).toBe("image/png");
  await expectAccessible(page);
});

test("a brand that is not named, in German", async ({ page }) => {
  await page.goto(`/de/check/result/${await seedFreeCheck("not-named")}`);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Gemini nennt Example School nicht");
  await expect(page.getByText("Stattdessen wird 1 Marke genannt.")).toBeVisible();
  await expect(page.locator("mark")).toHaveCount(1);
});

test("a running check moves on without a reload (REQ-8)", async ({ page }) => {
  const id = await seedFreeCheck("asking");
  await page.goto(`/en/check/result/${id}`);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Asking Gemini for you");
  await expect(page.getByRole("listitem").filter({ hasText: "Gemini searches the web" })).toContainText("in progress");
  await expectAccessible(page);
  await failFreeCheck(id);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("We could not finish this check", { timeout: 10_000 });
  await expect(page.getByRole("main").getByRole("link", { name: "Try again" })).toHaveAttribute("href", "/en/check/gemini");
});

test("an unreadable site and an unknown result say so", async ({ page }) => {
  await page.goto(`/en/check/result/${await seedFreeCheck("failed")}`);
  await expect(page.getByText("We could not work out from the home page of example.com")).toBeVisible();
  await page.goto("/en/check/result/00000000-0000-4000-8000-000000000000");
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("This result does not exist");
});
