import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

// The landings run with Cloudflare's test keys: the widget always passes, and the server verifies its token
// for real. Core has the free tool switched off here, so a complete submission ends in its refusal.
const TITLES = {
  en: ["chatgpt", "Does ChatGPT mention my business?"],
  de: ["gemini", "Nennt Gemini mein Unternehmen?"],
  fr: ["claude", "Claude cite-t-il mon entreprise ?"],
  es: ["chatgpt", "¿Aparece mi marca en ChatGPT?"],
} as const;

for (const [locale, [engine, title]] of Object.entries(TITLES)) {
  test(`landing ${locale}/${engine} (free-tool REQ-1)`, async ({ page }) => {
    const cloudflare: string[] = [];
    page.on("request", (r) => void (r.url().includes("challenges.cloudflare.com") && cloudflare.push(r.url())));
    const response = await page.goto(`/${locale}/check/${engine}`);
    expect(response?.status()).toBe(200);
    await expect(page.getByRole("heading", { level: 1 })).toHaveText(title);
    await expect(page.locator('link[rel="alternate"][hreflang="fr"]')).toHaveAttribute("href", new RegExp(`/fr/check/${engine}$`));
    for (const colorScheme of ["light", "dark"] as const) {
      await page.emulateMedia({ colorScheme });
      // Colours fade between themes: measure the final ones.
      await page.evaluate(() => Promise.all(document.getAnimations().map((x) => x.finished.catch(() => undefined))));
      expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze()).violations, colorScheme).toEqual([]);
    }
    // REQ-3: nothing from Cloudflare until the form is used.
    expect(cloudflare).toEqual([]);
  });
}

test("a check needs an email, passes Turnstile and reaches core (REQ-4, REQ-11, REQ-17)", async ({ page }) => {
  await page.goto("/en/check/chatgpt");
  await page.getByLabel("Your website").fill("example.com");
  const submit = page.getByRole("button", { name: "Ask ChatGPT" });
  await submit.click();
  // The browser stops at the empty required field.
  await expect(page.getByLabel("Your email")).toBeFocused();
  await page.getByLabel("Your email").fill("ana@example.com");
  await submit.click();
  const alert = page.getByRole("alert").filter({ hasText: "The check is not available right now." });
  await expect(alert).toBeVisible({ timeout: 20_000 });
  await expect(alert.getByRole("link", { name: "Create a free account" })).toHaveAttribute("href", "/en/signin");
  await expect(page.getByLabel("Your website")).toHaveValue("example.com");
});

test("an unknown engine is not found", async ({ page }) => {
  await page.goto("/en/check/perplexity");
  await expect(page.getByRole("heading", { level: 1, name: /Does/ })).toHaveCount(0);
});

test("the header, the footer and the blog lead to the check (free-tool T8a)", async ({ page }) => {
  await page.goto("/en/blog");
  await expect(page.getByRole("banner").getByRole("link", { name: "Free check" })).toHaveAttribute("href", "/en/check/chatgpt");
  await expect(page.getByRole("contentinfo").getByRole("link", { name: "Free check" })).toHaveAttribute("href", "/en/check/chatgpt");
  await page.locator('main a[href^="/en/blog/"]:not([href$=".xml"])').first().click();
  await page.getByRole("link", { name: "Ask ChatGPT one question, free" }).click();
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Does ChatGPT mention my business?");
});
