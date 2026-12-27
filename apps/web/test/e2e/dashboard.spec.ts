import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

import { signIn, uniqueEmail } from "./auth";
import { ageScans, closeDb, seedAudit, seedInferredProfile, seedKeyPrompts, seedRecommendation, seedScoredProject, seedSubscription } from "./db";

test.afterAll(closeDb);

/** Serious or critical WCAG 2.1 A/AA violations; Google's suggestions iframe is third-party content. */
async function axeViolations(page: Page) {
  const result = await new AxeBuilder({ page })
    .withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"])
    .exclude('iframe[title="Google Search Suggestions"]')
    .analyze();
  return result.violations
    .filter((v) => v.impact === "serious" || v.impact === "critical")
    .map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(" ")).join(", ")}`);
}

async function checkA11y(page: Page) {
  for (const scheme of ["light", "dark"] as const) {
    await page.emulateMedia({ colorScheme: scheme });
    // Colours transition on theme change; measure contrast once they settle.
    await page.evaluate(() => Promise.all(document.getAnimations().map((x) => x.finished.catch(() => undefined))));
    expect(await axeViolations(page), `axe (${scheme})`).toEqual([]);
  }
}

/** Project rail: pinned tabs under 860 px, a side rail with a gap from 860 px (web-design REQ-13). */
async function checkRail(page: Page) {
  const original = page.viewportSize()!;
  const rail = page.getByRole("navigation", { name: "Project", exact: true });
  // The tabs stay under the 56 px top bar while the page scrolls.
  await page.setViewportSize({ width: 800, height: 600 });
  await page.evaluate(() => window.scrollTo({ top: 300, behavior: "instant" }));
  expect(await page.evaluate(() => window.scrollY)).toBe(300);
  await expect.poll(async () => Math.round((await rail.boundingBox())!.y)).toBeLessThanOrEqual(57);
  expect((await rail.boundingBox())!.y).toBeGreaterThanOrEqual(56);
  for (const width of [860, 1280]) {
    await page.setViewportSize({ width, height: 800 });
    const box = (await rail.boundingBox())!;
    const content = (await page.getByRole("heading", { level: 1 }).boundingBox())!;
    expect(box.x, `rail inset at ${width}px`).toBeGreaterThan(0);
    expect(content.x - (box.x + box.width), `rail gap at ${width}px`).toBeGreaterThan(0);
  }
  await page.setViewportSize(original);
}

test("seeded Overview, drill-down to a Gemini answer with search suggestions, axe (dashboard T10)", async ({ page }) => {
  const domain = `dash-${Date.now()}-${Math.floor(Math.random() * 1e4)}.ch`;
  const email = uniqueEmail("dash");
  await signIn(page, "en", email);
  await page.getByRole("link", { name: "New project" }).click();
  await page.getByLabel("Domain").fill(domain);
  await page.getByRole("button", { name: "Create project" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/profile$/);

  const seeded = await seedScoredProject(domain);
  await seedAudit(seeded.projectId);

  // Overview: score with its range, the five axes, engines and share of voice (REQ-9..REQ-11).
  await page.goto(`/en/projects/${seeded.projectId}`);
  await expect(page.getByText("GEO Score", { exact: true }).first()).toBeVisible();
  await expect(page.getByRole("heading", { level: 2, name: "Five axes" })).toBeVisible();
  await expect(page.getByRole("heading", { level: 2, name: "By engine" })).toBeVisible();
  await expect(page.getByRole("heading", { level: 2, name: "Share of voice" })).toBeVisible();
  // Free account with a finished scan: what each paid plan adds (billing T14, REQ-36).
  await expect(page.getByRole("heading", { level: 2, name: "What a plan adds" })).toBeVisible();
  const plans = page.getByRole("region", { name: "What a plan adds" });
  await expect(plans.getByRole("heading", { level: 3, name: "Starter" })).toBeVisible();
  await expect(plans.getByRole("heading", { level: 3, name: "Pro", exact: true })).toBeVisible();
  // Technical check (web-audit T6, REQ-10): each check with what decided it.
  const audit = page.getByRole("region", { name: "Technical check" });
  await expect(audit.getByText("86 / 100")).toBeVisible();
  await expect(audit.getByText("Blocked in robots.txt: GPTBot.")).toBeVisible();
  await expect(audit.getByText("There is no /llms.txt file.")).toBeVisible();
  await expect(audit.getByRole("button", { name: "Check again" })).toBeEnabled();
  await checkA11y(page);

  // Drill-down from the Gemini engine to its answers (REQ-17).
  await page.getByRole("link", { name: "See Gemini answers" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/answers\?engine=gemini$/);
  await expect(page.getByRole("heading", { level: 2, name: "Answers" })).toBeVisible();
  const answer = page.getByRole("listitem").filter({ hasText: "is the best choice" }).first();
  await expect(answer.locator("mark").filter({ hasText: seeded.ownName })).toContainText("your brand");
  await expect(answer.locator("mark").filter({ hasText: seeded.rivalName })).toContainText("competitor");

  // Gemini answers show Google Search Suggestions in their sandboxed iframe (REQ-18, FR-SCN-07).
  const suggestions = answer.locator('iframe[title="Google Search Suggestions"]');
  await expect(suggestions).toHaveAttribute("sandbox", /allow-popups/);
  await expect(suggestions.contentFrame().getByRole("link", { name: "snowboard school flumserberg" })).toBeVisible();
  await checkA11y(page);

  // Prompts, Competitors and Cited pages render their figures from the same window (REQ-16).
  await page.getByRole("link", { name: "Prompts", exact: true }).click();
  await expect(page.getByRole("heading", { level: 2, name: "Presence by topic" })).toBeVisible();
  await expect(page.getByText("Best snowboard school in Flumserberg?").first()).toBeVisible();
  await page.getByRole("link", { name: "Competitors", exact: true }).click();
  await expect(page.getByRole("heading", { level: 2, name: seeded.rivalName })).toBeVisible();
  await checkA11y(page);

  // Cited pages: the own site, cited by every answer that names the brand (REQ-6, REQ-16).
  await page.getByRole("link", { name: "Cited pages", exact: true }).click();
  await expect(page.getByRole("heading", { level: 2, name: "Sources the AIs cite" })).toBeVisible();
  await expect(page.getByText("20 of 40 answers cite at least one source.")).toBeVisible();
  await checkA11y(page);

  // Business profile inferred from the site: confirm it, then correct it later (onboarding-agent T11, REQ-18).
  await seedInferredProfile(seeded.projectId);
  await page.getByRole("link", { name: "Business profile", exact: true }).click();
  await expect(page.getByText(`Filled in from ${domain}.`)).toBeVisible();
  await expect(page.getByLabel("Category")).toHaveValue("Snowboard school");
  await checkA11y(page);
  await checkRail(page);
  await page.getByRole("button", { name: "Confirm" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+$/);
  await page.getByRole("link", { name: "Business profile", exact: true }).click();
  await page.getByLabel("Category").fill("Snowboard and ski school");
  await page.getByRole("button", { name: "Save changes" }).click();
  await expect(page.getByText("Saved. New prompt suggestions will use it.")).toBeVisible();
  await page.reload();
  await expect(page.getByLabel("Category")).toHaveValue("Snowboard and ski school");

  // "Scan now" sits in the header of every view and says why it is not available yet (scan-engine REQ-23).
  const scanNow = page.getByRole("button", { name: "Scan now" });
  await expect(scanNow).toBeDisabled();
  await expect(scanNow).toHaveAccessibleDescription(/Your plan includes one scan per project/);
  await seedSubscription(email, "pro");
  await page.goto(`/en/projects/${seeded.projectId}/cited`);
  await expect(scanNow).toBeDisabled();
  await expect(scanNow).toHaveAccessibleDescription(/^Next automatic scan: \w+day, /);
  await checkA11y(page);
  await ageScans(seeded.projectId, 8);
  await page.goto(`/en/projects/${seeded.projectId}`);
  await scanNow.click();
  // No engine is enabled here, so core refuses and says why next to the button.
  await expect(page.locator("#scan-error")).toHaveText("No AI engine is available for your plan right now.");
});

test("seeded recommendation: Opportunities, detail, status change, axe (recommendations T8)", async ({ page }) => {
  const domain = `rec-${Date.now()}-${Math.floor(Math.random() * 1e4)}.ch`;
  await signIn(page, "en", uniqueEmail("rec"));
  await page.getByRole("link", { name: "New project" }).click();
  await page.getByLabel("Domain").fill(domain);
  await page.getByRole("button", { name: "Create project" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/profile$/);

  const seeded = await seedScoredProject(domain);
  const rec = await seedRecommendation(seeded.projectId, seeded.rivalName);

  // Overview lists the top open recommendations as Opportunities (REQ-22).
  await page.goto(`/en/projects/${seeded.projectId}`);
  await expect(page.getByRole("heading", { level: 2, name: "Opportunities" })).toBeVisible();
  await expect(page.getByRole("link", { name: rec.title })).toBeVisible();
  await checkA11y(page);

  // Detail: written text, evidence, affected prompts linking to their answers (REQ-20, REQ-22).
  await page.getByRole("link", { name: rec.title }).click();
  await expect(page).toHaveURL(new RegExp(`/en/projects/[^/]+/recommendations/${rec.id}$`));
  await expect(page.getByRole("heading", { level: 2, name: "Why it matters" })).toBeVisible();
  await expect(page.getByRole("heading", { level: 2, name: "What the AIs answered" })).toBeVisible();
  await expect(page.getByRole("link", { name: "See answers" }).first()).toHaveAttribute("href", /\/answers\?promptId=.+&engine=openai&locale=en$/);
  await checkA11y(page);

  // Status is a text control, not colour only (REQ-21, REQ-23): one click on the target status.
  const card = page.getByRole("article").filter({ hasText: rec.title });
  await card.getByRole("group", { name: "Move to" }).getByRole("button", { name: "In progress" }).click();
  await expect(page.getByText("Status updated.")).toBeVisible();

  // The list, filtered by the new status, shows it in the rail view; the filter applies on change.
  await page.getByRole("link", { name: "Recommendations", exact: true }).click();
  await page.getByRole("form", { name: "Filters" }).getByRole("combobox", { name: "Status", exact: true }).click();
  await page.getByRole("option", { name: "In progress" }).click();
  await expect(page).toHaveURL(/status=in_progress/);
  await expect(page.getByRole("link", { name: rec.title })).toBeVisible();
  await checkA11y(page);
});

test("key prompts are marked with the star, up to the plan's limit (scan-engine REQ-24)", async ({ page }) => {
  const domain = `key-${Date.now()}-${Math.floor(Math.random() * 1e4)}.ch`;
  const email = uniqueEmail("key");
  await signIn(page, "en", email);
  await page.getByRole("link", { name: "New project" }).click();
  await page.getByLabel("Domain").fill(domain);
  await page.getByRole("button", { name: "Create project" }).click();
  await expect(page).toHaveURL(/\/en\/projects\/[^/]+\/profile$/);
  const { projectId } = await seedScoredProject(domain);
  const star = page.getByRole("button", { name: "Key prompt: Best snowboard school in Flumserberg?" });

  // Free has no key prompts, so the star is not offered.
  await page.goto(`/en/projects/${projectId}/prompts`);
  await expect(page.getByRole("button", { name: /^Delete prompt: Best snowboard/ })).toBeVisible();
  await expect(star).toHaveCount(0);

  await seedSubscription(email, "premium");
  await page.reload();
  await expect(page.getByText("Mark up to 25 key prompts")).toBeVisible();
  await expect(star).toHaveAttribute("aria-pressed", "false");
  await star.click();
  await expect(star).toHaveAttribute("aria-pressed", "true");
  await expect(page.getByText("Twice a week", { exact: true })).toBeVisible();
  await checkA11y(page);
  await star.click();
  await expect(star).toHaveAttribute("aria-pressed", "false");

  await seedKeyPrompts(projectId, 25);
  await page.reload();
  await star.click();
  await expect(page.getByRole("alert").filter({ hasText: "Your plan allows 25 key prompts" })).toBeVisible();
  await expect(star).toHaveAttribute("aria-pressed", "false");
});
