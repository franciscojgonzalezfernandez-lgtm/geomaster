import { readFile } from "node:fs/promises";

import { expect, test } from "@playwright/test";

import { signIn, uniqueEmail } from "./auth";
import { closeDb, closeNotification, seedScanNotification, seedSubscription } from "./db";

test.afterAll(closeDb);

const DELIVER = "/api/notifications/deliver";

/** Core posts a claimed notification's id and web sends it; nothing else can be sent (specs/notifications T2). */
test("a claimed scan notification is emailed once in the reader's language", async ({ page, request }) => {
  const email = uniqueEmail("notify");
  const domain = `notify-${Date.now()}.ch`;
  await signIn(page, "de", email);
  await page.goto("/de/projects/new");
  await page.getByLabel("Domain").fill(domain);
  await page.locator('main form button[type="submit"]').click();
  await expect(page).toHaveURL(/\/de\/projects\/[^/]+\/profile$/);
  await seedSubscription(email, "pro");

  const id = await seedScanNotification(domain);
  expect((await request.post(DELIVER, { data: { id } })).status()).toBe(204);
  const log = await readFile(process.env.WEB_LOG!, "utf8");
  expect(log).toContain(`[notification] scan_finished ${email} (de) Neuer Scan für ${domain}: GEO Score 48,2`);

  await closeNotification(id);
  expect((await request.post(DELIVER, { data: { id } })).status(), "already sent").toBe(410);
});

test("anything but a claimed notification is refused", async ({ request }) => {
  expect((await request.post(DELIVER, { data: { id: "00000000-0000-4000-8000-000000000000" } })).status()).toBe(410);
  expect((await request.post(DELIVER, { data: { id: "x' OR 1=1", to: "someone@example.com" } })).status()).toBe(410);
  expect((await request.post(DELIVER, { data: "not json", headers: { "Content-Type": "text/plain" } })).status()).toBe(410);
  expect((await request.get(DELIVER)).status()).toBe(405);
});
