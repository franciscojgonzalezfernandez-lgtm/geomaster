import { readFile } from "node:fs/promises";

import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";

import { signIn, uniqueEmail } from "./auth";
import { closeDb, closeNotification, seedScanNotification, seedSubscription, seedWeeklyNotification } from "./db";

test.afterAll(closeDb);

const DELIVER = "/api/notifications/deliver";

/** Core posts a claimed notification's id and web sends it; nothing else can be sent (specs/notifications T2). */
test("a claimed scan notification is emailed once in the reader's language", async ({ page, request, browser }) => {
  const email = uniqueEmail("notify");
  const domain = `notify-${Date.now()}.ch`;
  await signIn(page, "de", email);
  await page.goto("/de/projects/new");
  await page.getByLabel("Domain").fill(domain);
  await page.locator('main form button[type="submit"]').click();
  await expect(page).toHaveURL(/\/de\/projects\/[^/]+\/profile$/);
  await seedSubscription(email, "pro");

  const { id, token } = await seedScanNotification(domain);
  expect((await request.post(DELIVER, { data: { id } })).status()).toBe(204);
  const log = await readFile(process.env.WEB_LOG!, "utf8");
  expect(log).toContain(`[notification] scan_finished ${email} (de) Neuer Scan für ${domain}: GEO Score 48,2`);

  await closeNotification(id);
  expect((await request.post(DELIVER, { data: { id } })).status(), "already sent").toBe(410);

  // The link in the email works signed out, asks first, and shows up in the account settings (T3).
  const signedOut = await browser.newContext();
  const visitor = await signedOut.newPage();
  await visitor.goto(`/de/unsubscribe?token=${token}`);
  const stop = visitor.getByRole("button", { name: "Diese E-Mails abbestellen" });
  await expect(stop).toBeVisible();
  expect((await new AxeBuilder({ page: visitor }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze()).violations).toEqual([]);
  await page.goto("/de/settings/account");
  const choice = page.getByRole("checkbox", { name: /E-Mail senden/ });
  await expect(choice).toBeChecked();
  await stop.click();
  await expect(visitor.getByRole("heading", { name: "Scan-E-Mails sind ausgeschaltet" })).toBeVisible();
  await signedOut.close();

  await page.reload();
  await expect(choice).not.toBeChecked();
  await choice.check();
  await page.getByRole("button", { name: "Speichern" }).click();
  await expect(page.getByText("Gespeichert.")).toBeVisible();
  await expect(choice).toBeChecked();
  expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze()).violations).toEqual([]);

  // The mail client's own button (RFC 8058): one POST, no page.
  const oneClick = `/api/notifications/unsubscribe?token=${token}`;
  expect((await request.post(oneClick, { form: { "List-Unsubscribe": "One-Click" } })).status()).toBe(200);
  await page.reload();
  await expect(choice).not.toBeChecked();

  // The weekly summary has its own switch and link (T5), untouched by the ones above.
  const weekly = page.getByRole("checkbox", { name: /Wöchentliche Übersicht/ });
  await expect(weekly).toBeChecked();
  const weeklyId = await seedWeeklyNotification(domain);
  expect((await request.post(DELIVER, { data: { id: weeklyId } })).status()).toBe(204);
  expect(await readFile(process.env.WEB_LOG!, "utf8")).toContain(`[notification] weekly_summary ${email} (de) Ihre Woche auf GEOMASTER: 2 Projekte`);
  await page.goto(`/de/unsubscribe?token=${token}&kind=weekly`);
  await expect(page.getByRole("heading", { name: "Wöchentliche Übersicht abbestellen" })).toBeVisible();
  await page.getByRole("button", { name: "Diese E-Mails abbestellen" }).click();
  await expect(page.getByRole("heading", { name: "Die wöchentliche Übersicht ist ausgeschaltet" })).toBeVisible();
  expect((await request.post(DELIVER, { data: { id: weeklyId } })).status(), "opted out meanwhile").toBe(410);
  await page.goto("/de/settings/account");
  await expect(weekly).not.toBeChecked();
});

test("anything but a claimed notification is refused", async ({ request }) => {
  expect((await request.post(DELIVER, { data: { id: "00000000-0000-4000-8000-000000000000" } })).status()).toBe(410);
  expect((await request.post(DELIVER, { data: { id: "x' OR 1=1", to: "someone@example.com" } })).status()).toBe(410);
  expect((await request.post(DELIVER, { data: "not json", headers: { "Content-Type": "text/plain" } })).status()).toBe(410);
  expect((await request.get(DELIVER)).status()).toBe(405);
});

test("an unsubscribe link that opens nothing says so", async ({ page, request }) => {
  const url = "/api/notifications/unsubscribe?token=00000000-0000-4000-8000-000000000000";
  expect((await request.post(url)).status()).toBe(404);
  await page.goto(url);
  await expect(page).toHaveURL(/\/en\/unsubscribe\?token=/);
  await page.getByRole("button", { name: "Stop these emails" }).click();
  await expect(page.getByRole("main").getByRole("alert")).toContainText("This link does not work");
});
