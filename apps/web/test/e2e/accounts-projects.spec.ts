import { readFile } from "node:fs/promises";

import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

import { signIn, uniqueEmail } from "./auth";
import { closeDb, interfaceLocale, seedSubscription } from "./db";

test.afterAll(closeDb);

test("sign in → create project → list (EN)", async ({ page }) => {
  const email = uniqueEmail("en");
  await signIn(page, "en", email);

  await expect(page.getByRole("heading", { level: 1, name: "Projects" })).toBeVisible();
  await expect(page.getByText("No projects yet")).toBeVisible();
  await expect(page.getByText("0 of 1 domains on the Free plan")).toBeVisible();

  // Public pages know the visitor is signed in: "My projects", never "Sign in" (web-design REQ-24).
  await page.goto("/en/pricing");
  await expect(page.getByRole("link", { name: "My projects" }).first()).toBeVisible();
  await expect(page.getByRole("link", { name: "Sign in", exact: true })).toHaveCount(0);
  await expect(page.getByRole("link", { name: "My projects" }).first()).toHaveAttribute("href", "/en/projects");
  // A full load, not a client click: the router keeps the pricing page hidden in the DOM, and its
  // "Free" plan headings would then match the setup step's plan badge below.
  await page.goto("/en/projects");
  await expect(page.getByRole("heading", { level: 1, name: "Projects" })).toBeVisible();

  await page.getByRole("link", { name: "New project" }).click();
  // Free measures one language: a radio group, so picking another moves the choice.
  await expect(page.getByRole("radio", { name: "English" })).toBeChecked();
  await page.getByRole("radio", { name: "German" }).check();
  await expect(page.getByRole("radio", { name: "English" })).not.toBeChecked();
  await page.getByRole("radio", { name: "English" }).check();
  await page.getByLabel("Domain").fill("https://www.Example-E2E.ch/path");
  await page.getByLabel("Region or city (optional)").fill("Zürich");
  await page.getByRole("button", { name: "Create project" }).click();

  // Next step: the business profile (onboarding-agent T11). Core runs without a model key here, so
  // the form opens empty and the user fills it in; confirming continues to the next setup step.
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/profile$/);
  await expect(page.getByRole("heading", { level: 2, name: "Is this your business?" })).toBeVisible();
  await expect(page.getByText("The description could not be filled in automatically.")).toBeVisible();
  await page.getByLabel("Brand").fill("Example");
  await page.getByLabel("Category").fill("Snowboard school");
  await page.getByRole("button", { name: "Confirm" }).click();

  // Guided first run (onboarding-agent T7): competitors, then the first scan; every step can be skipped.
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/setup\/competitors$/);
  await expect(page.getByRole("heading", { level: 2, name: "Who do you compete with?" })).toBeVisible();
  await expect(page.getByRole("navigation", { name: "Project setup" }).locator('[aria-current="step"]')).toContainText("Competitors");
  // Competitors are detected on arrival (T12). No model key here, so detection fails and the manual form
  // opens; a competitor added by hand shows in the same list a detected one would.
  await expect(page.getByText("We could not analyse your business right now.")).toBeVisible();
  await page.getByLabel("Name", { exact: true }).fill("Rival School");
  await page.getByLabel("Domain (optional)").fill("rival-school.ch");
  await page.getByRole("button", { name: "Add competitor" }).click();
  const found = page.getByRole("list", { name: "Competitors we found" });
  await expect(found.getByText("Rival School")).toBeVisible();
  await expect(found.getByText("rival-school.ch")).toBeVisible();
  await expect(found.getByRole("button", { name: "Delete competitor Rival School" })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze()).violations).toEqual([]);
  await page.getByRole("link", { name: "Continue" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/setup\/scan$/);
  await expect(page.getByRole("heading", { level: 2, name: "Ready to measure" })).toBeVisible();
  await expect(page.getByText("Free", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Scan now" })).toBeVisible();
  expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze()).violations).toEqual([]);
  await page.getByRole("link", { name: "Later" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+$/);

  await page.goto("/en/projects");
  const card = page.getByRole("listitem").filter({ hasText: "example-e2e.ch" });
  await expect(card).toBeVisible();
  await expect(card).toContainText("English");
  await expect(card).toContainText("Zürich, Switzerland");
  await expect(page.getByText("1 of 1 domains on the Free plan")).toBeVisible();

  // REQ-12: the Free plan allows one domain; the second is rejected with a localized message.
  await page.getByRole("link", { name: "New project" }).click();
  await page.getByLabel("Domain").fill("second-e2e.ch");
  await page.getByRole("button", { name: "Create project" }).click();
  await expect(page.locator("#form-error")).toHaveText("Your plan allows 1 domain. Upgrade to add more.");

  // Account settings (T12): download everything, then delete the account. Same session on purpose, see above.
  await page.getByRole("link", { name: "Settings" }).click();
  await expect(page.getByRole("heading", { level: 1, name: "Account" })).toBeVisible();
  await expect(page.getByText(email)).toBeVisible();
  const axe = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
  expect(axe.violations).toEqual([]);

  // Billing (billing T13): what the plan offers and uses, and a paid subscription's downgrade page.
  await page.getByRole("link", { name: "Billing", exact: true }).click();
  await expect(page.getByRole("heading", { level: 2, name: "What your plan includes" })).toBeVisible();
  await expect(page.getByText("1 of 1 in use").first()).toBeVisible();
  await seedSubscription(email, "pro");
  await page.goto("/en/settings/billing");
  await page.getByRole("link", { name: "Cancel and go to Free" }).click();
  await expect(page.getByRole("heading", { level: 1, name: "Before you leave Pro" })).toBeVisible();
  await expect(page.getByText("No more answers from Gemini and Claude.")).toBeVisible();
  await expect(page.getByRole("button", { name: "Continue and cancel" })).toBeVisible();
  const axeChange = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
  expect(axeChange.violations).toEqual([]);
  await seedSubscription(email, "free");
  await page.goto("/en/settings/account");

  const downloading = page.waitForEvent("download");
  await page.getByRole("link", { name: "Download data" }).click();
  const download = await downloading;
  expect(download.suggestedFilename()).toMatch(/^geomaster-export-\d{4}-\d{2}-\d{2}\.json$/);
  const data = JSON.parse(await readFile(await download.path(), "utf8"));
  expect(data.user.email).toBe(email);
  expect(data.projects.map((p: { domain: string }) => p.domain)).toEqual(["example-e2e.ch"]);
  expect(data.business_profiles[0].brand).toBe("Example");

  const remove = page.getByRole("button", { name: "Delete account for good" });
  await page.getByLabel("Type your email address to confirm").fill("someone-else@example.com");
  await expect(remove).toBeDisabled();
  await page.getByLabel("Type your email address to confirm").fill(email);
  await remove.click();
  await expect(page).toHaveURL(/\/en\/account-deleted$/);
  await expect(page.getByRole("heading", { level: 1, name: "Your account is deleted" })).toBeVisible();
  expect(await interfaceLocale(email)).toBeUndefined();
  expect((await page.context().cookies()).filter((c) => c.name.includes("session_token"))).toEqual([]);
  await page.goto("/en/projects");
  await expect(page).toHaveURL(/\/en\/signin$/);
});

test("project page: prompts, localized scan refusal (scan-engine T13) and brands editor (extraction-analysis T10)", async ({ page }) => {
  await signIn(page, "en", uniqueEmail("scan"));
  await page.getByRole("link", { name: "New project" }).click();
  await page.getByLabel("Domain").fill("scan-e2e.ch");
  await page.getByRole("button", { name: "Create project" }).click();
  // Skip the whole guided first run: profile, competitors, first scan.
  await page.getByRole("link", { name: "Skip for now" }).click();
  await expect(page).toHaveURL(/\/setup\/competitors$/);
  await page.getByRole("link", { name: "Skip for now" }).click();
  await page.getByRole("link", { name: "Later" }).click();

  await expect(page.getByRole("heading", { level: 1, name: "scan-e2e.ch" })).toBeVisible();
  // Overview before any scan: the empty state leads to "Scan now" (dashboard REQ-13).
  await expect(page.getByRole("heading", { level: 2, name: "No results yet" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Scan now" })).toBeVisible();

  await page.getByRole("link", { name: "Prompts" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/prompts$/);
  await expect(page.getByText("No scans yet")).toBeVisible();
  await expect(page.getByText("0 of 12 prompts on your plan")).toBeVisible();

  await page.getByLabel("Prompt", { exact: true }).fill("Best snowboard school in Flumserberg?");
  // The filter bar above also has a "Topic" select; target the prompt form's own.
  await page.locator("#prompt-topic").click();
  await page.getByRole("option", { name: "Comparison" }).click();
  await page.getByRole("button", { name: "Add prompt" }).click();
  await expect(page.getByRole("heading", { level: 3, name: "Comparison" })).toBeVisible();
  await expect(page.getByText("Best snowboard school in Flumserberg?")).toBeVisible();
  await expect(page.getByText("1 of 12 prompts on your plan")).toBeVisible();

  // CI core runs with no engine enabled, so core refuses with reason no_engines (409).
  await page.getByRole("button", { name: "Scan now" }).click();
  await expect(page.locator("#scan-error")).toHaveText("No AI engine is available for your plan right now.");

  await page.getByRole("button", { name: "Delete prompt: Best snowboard school in Flumserberg?" }).click();
  await expect(page.getByText("No prompts yet")).toBeVisible();

  // Brands editor: competitor within the plan limit, alias, duplicate refused (extraction-analysis T10).
  // Same session on purpose: Better Auth allows few magic links per minute, and every test signs in.
  await page.getByRole("link", { name: "Competitors" }).click();

  await expect(page.getByRole("heading", { level: 3, name: "Your brand" })).toBeVisible();
  await expect(page.getByText("0 of 3 competitors on your plan")).toBeVisible();

  // Core has no model key in CI: suggestions say so and the form below still works (onboarding-agent T6).
  await page.getByRole("button", { name: "Suggest competitors" }).click();
  await expect(page.getByText("Suggestions are not available right now.")).toBeVisible();

  const add = page.locator("form").filter({ has: page.getByRole("heading", { name: "Add a competitor" }) });
  await add.getByLabel("Name", { exact: true }).fill("Snowboard Heroes");
  await add.getByLabel("Domain (optional)").fill("snowboard-heroes.ch");
  await add.getByLabel("Other names (optional)").fill("Heroes Flumserberg");
  await add.getByRole("button", { name: "Add competitor" }).click();
  await expect(page.getByText("1 of 3 competitors on your plan")).toBeVisible();
  await expect(page.getByRole("button", { name: "Delete alias Heroes Flumserberg from Snowboard Heroes" })).toBeVisible();

  // Same domain as an existing competitor: core refuses it (REQ-2).
  await add.getByLabel("Name", { exact: true }).fill("Heroes Again");
  await add.getByLabel("Domain (optional)").fill("snowboard-heroes.ch");
  await add.getByRole("button", { name: "Add competitor" }).click();
  await expect(add.getByRole("alert")).toHaveText("This matches a brand already in the project.");

  await page.getByRole("button", { name: "Delete competitor Snowboard Heroes" }).click();
  await expect(page.getByText("No competitors yet.")).toBeVisible();
});

test("new users start in their sign-in language; the switcher persists it (REQ-15, REQ-16)", async ({ page }) => {
  const email = uniqueEmail("de");
  await signIn(page, "de", email);
  await expect(page.getByRole("heading", { level: 1, name: "Projekte" })).toBeVisible();
  expect(await interfaceLocale(email)).toBe("de");

  // Keyboard path of the select: open, type ahead to "Français", choose.
  await page.getByRole("combobox", { name: "Sprache der Oberfläche" }).focus();
  await page.keyboard.press("Enter");
  await page.keyboard.type("fr");
  await page.keyboard.press("Enter");
  await expect(page).toHaveURL(/\/fr\/projects$/);
  await expect(page.getByRole("heading", { level: 1, name: "Projets" })).toBeVisible();
  await expect.poll(() => interfaceLocale(email)).toBe("fr");

  // The stored language wins over the URL.
  await page.goto("/en/projects");
  await expect(page).toHaveURL(/\/fr\/projects$/);

  // Phones: nothing wider than the screen; the header controls are in a menu (web-design REQ-22).
  await page.setViewportSize({ width: 320, height: 640 });
  const signOut = page.getByRole("button", { name: "Se déconnecter" });
  await expect(signOut).toBeHidden();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
  const menu = page.getByRole("button", { name: "Menu" });
  await menu.click();
  await expect(signOut).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
  await page.keyboard.press("Escape");
  await expect(signOut).toBeHidden();
  await expect(menu).toBeFocused();
  await menu.click();
  await signOut.click();
  await expect(page).toHaveURL(/\/fr\/signin$/);
});

test("signed-out visitors are sent to sign-in", async ({ page }) => {
  await page.goto("/es");
  await expect(page.getByRole("link", { name: "Iniciar sesión" }).first()).toBeVisible();
  await expect(page.getByRole("link", { name: "Mis proyectos" })).toHaveCount(0);
  await page.goto("/es/projects");
  await expect(page).toHaveURL(/\/es\/signin$/);
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Inicia sesión en GEOMASTER");
});
