import { expect, type Page } from "@playwright/test";

import { magicLinkFromLog } from "./db";

export const uniqueEmail = (tag: string) => `e2e-${tag}-${Date.now()}-${Math.floor(Math.random() * 1e6)}@example.com`;

/** Magic-link sign-in through the web's logged link (EMAIL_TRANSPORT=log). */
export async function signIn(page: Page, locale: string, email: string) {
  await page.goto(`/${locale}/signin`);
  await page.locator('input[type="email"]').fill(email);
  await page.locator('form button[type="submit"]').click();
  await expect(page.getByRole("status")).toContainText(email);
  const link = await magicLinkFromLog(email);
  expect(link).toContain(`callbackURL=${encodeURIComponent(`/${locale}/projects`)}`);
  await page.goto(link);
  await expect(page).toHaveURL(new RegExp(`/${locale}/projects$`));
}
