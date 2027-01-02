import { expect, type Page } from '@playwright/test';

/** Likes someone on Discover. Who comes first is the server's choice, so the others are passed on until they are shown. */
export async function likeOnDiscover(page: Page, name: string) {
  await page.goto('/app/discover');
  const card = page.getByRole('article');
  for (let others = 0; others < 5; others++) {
    await expect(card).toBeVisible();
    const shown = await card.getByRole('heading', { level: 2 }).innerText();
    if (shown.startsWith(name)) break;
    await card.getByRole('button', { name: 'Pass' }).click();
    await expect(page.getByRole('heading', { level: 2, name: shown })).toHaveCount(0);
  }
  await card.filter({ hasText: name }).getByRole('button', { name: 'Like' }).click();
}
