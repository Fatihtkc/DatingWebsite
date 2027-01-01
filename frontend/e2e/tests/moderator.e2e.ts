import { expect, test } from '@playwright/test';
import { MODERATOR, SELIN } from '../support/accounts';
import { login } from '../support/auth';
import { testPng } from '../support/png';

test.describe.configure({ mode: 'serial' });

test('a moderator approves a member waiting for approval', async ({ page }) => {
  await login(page, MODERATOR, /\/moderator$/);
  await expect(page.getByRole('heading', { name: 'Moderation' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Members' })).toBeVisible(); // statistics (moderators only)

  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Awaiting approval' }).click();
  const selin = page.getByRole('listitem').filter({ hasText: SELIN.name });
  await expect(selin.getByText('Awaiting approval')).toBeVisible();
  await selin.getByRole('button', { name: 'Approve' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Approve' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: SELIN.name })).toHaveCount(0);
});

test('a member uploads a photo and a moderator approves it', async ({ browser }) => {
  const memberContext = await browser.newContext();
  const member = await memberContext.newPage();
  await login(member, SELIN, /\/app\/discover$/);
  await member.goto('/app/settings/profile');
  await member.locator('input[type="file"]').setInputFiles({ name: 'selin.png', mimeType: 'image/png', buffer: testPng(400, 400, [208, 44, 90]) });
  await member.getByRole('button', { name: 'Replace my photos' }).click();
  await member.getByRole('dialog').getByRole('button', { name: 'Replace photos' }).click();
  await expect(member.getByRole('dialog')).toBeHidden();
  await member.goto('/app/profile');
  await expect(member.getByRole('status').getByText('Under review')).toBeVisible();

  const moderatorContext = await browser.newContext();
  const page = await moderatorContext.newPage();
  await login(page, MODERATOR, /\/moderator$/);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Photos' }).click();
  const row = page.getByRole('listitem').filter({ hasText: SELIN.firstName }).first();
  await expect(row).toBeVisible();
  await row.getByRole('button', { name: 'Approve' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Approve' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: SELIN.firstName })).toHaveCount(0);

  await member.reload();
  await expect(member.getByRole('status').getByText('Under review')).toHaveCount(0);
  await expect(member.getByRole('img', { name: /Photo 1 of 1/ })).toBeVisible();

  await memberContext.close();
  await moderatorContext.close();
});
