import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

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

/** Serious or critical WCAG 2.1 A/AA violations. */
async function axeViolations(page: Page) {
  const result = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
  return result.violations
    .filter((v) => v.impact === "serious" || v.impact === "critical")
    .map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(" ")).join(", ")}`);
}

/** Landing sections (specs/web-design T11): content complete without motion, ticker can pause, axe clean. */
test.describe("landing sections", () => {
  test("score counts up when scrolled to; the ticker pauses", async ({ page }) => {
    await page.goto("/en");
    const score = page.getByRole("region", { name: "A score with its range" });
    await expect(score.getByText("95 % interval 41–53")).toBeVisible();
    await score.scrollIntoViewIfNeeded();
    await expect(score.getByText("47", { exact: true })).toBeVisible();
    await expect(score.getByRole("list", { name: "Answers that name you, by engine" }).getByRole("listitem")).toHaveCount(3);

    const ticker = page.getByRole("region", { name: "What we measure" });
    await expect(ticker.getByRole("list", { name: "What we measure" }).getByText("German", { exact: true })).toBeAttached();
    await ticker.getByLabel("Pause the moving list").check();
    const row = ticker.getByRole("list", { name: "What we measure" });
    expect(await row.evaluate((el) => getComputedStyle(el).animationPlayState)).toBe("paused");
  });

  test("demo answer reveals with the brand highlighted; landing FAQ opens (T12)", async ({ page }) => {
    await page.goto("/en");
    const answer = page.getByRole("region", { name: "What an answer looks like" });
    // Full text is in the served HTML whatever the animation does.
    await expect(answer.getByRole("figure")).toContainText("are other options.");
    await answer.scrollIntoViewIfNeeded();
    const brand = answer.locator("mark");
    await expect(brand).toHaveText("Ride Flumserberg");
    await expect(answer.getByRole("listitem").last()).toHaveCSS("opacity", "1");
    await answer.getByRole("button", { name: "Replay the answer" }).click();
    await expect(answer.getByRole("listitem").last()).toHaveCSS("opacity", "1");

    const faq = page.getByRole("region", { name: "Questions" });
    await faq.getByText("Which engines do you test?").click();
    await expect(faq.getByText(/through their official APIs/)).toBeVisible();
    const ld = await page.locator('script[type="application/ld+json"]').first().textContent();
    expect(ld).toContain('"FAQPage"');
  });

  test("reduced motion shows final states; axe clean in both themes", async ({ page }) => {
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.goto("/de");
    await expect(page.getByRole("region", { name: "Ein Score mit Spannweite" }).getByText("47", { exact: true })).toBeVisible();
    await expect(page.getByRole("heading", { level: 2, name: "So läuft ein Scan" })).toBeVisible();
    await expect(page.getByRole("region", { name: "So sieht eine Antwort aus" }).getByRole("button")).toHaveCount(0);
    const ticker = page.getByRole("region", { name: "Was wir messen" });
    expect(await ticker.locator("ul").first().evaluate((el) => getComputedStyle(el).animationName)).toBe("none");
    for (const scheme of ["light", "dark"] as const) {
      await page.emulateMedia({ colorScheme: scheme, reducedMotion: "reduce" });
      // Colours transition on theme change; measure contrast once they settle (nothing loops here).
      await page.evaluate(() => Promise.all(document.getAnimations().map((x) => x.finished.catch(() => undefined))));
      expect(await axeViolations(page), `axe (${scheme})`).toEqual([]);
    }
  });
});
