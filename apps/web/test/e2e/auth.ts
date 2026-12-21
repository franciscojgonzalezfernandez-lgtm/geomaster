import { expect, type Page } from "@playwright/test";

import { magicLinkFromLog } from "./db";

export const uniqueEmail = (tag: string) => `e2e-${tag}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.com`;

/** Magic-link sign-in through the web's logged link (EMAIL_TRANSPORT=log). */
export async function signIn(page: Page, locale: string, email: string) {
  await page.goto(`/${locale}/signin`);
  await page.locator('input[type="email"]').fill(email);
  // Better Auth rate-limits sign-in per IP; back-to-back specs can hit it. Wait as told and retry (at most 3 tries).
  for (let attempt = 1; ; attempt++) {
    const sent = page.waitForResponse((r) => r.url().includes("/api/auth/sign-in/magic-link"));
    await page.locator('form button[type="submit"]').click();
    const response = await sent;
    if (response.status() !== 429 || attempt === 3) break;
    const retryAfter = Number((await response.allHeaders())["x-retry-after"] ?? "10");
    await page.waitForTimeout((retryAfter + 1) * 1000);
  }
  await expect(page.getByRole("status")).toContainText(email);
  const link = await magicLinkFromLog(email);
  expect(link).toContain(`callbackURL=${encodeURIComponent(`/${locale}/projects`)}`);
  await page.goto(link);
  await expect(page).toHaveURL(new RegExp(`/${locale}/projects$`));
}
