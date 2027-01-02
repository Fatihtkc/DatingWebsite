import { expect, test } from '@playwright/test';
import { KEREM, MANAGER } from '../support/accounts';
import { login } from '../support/auth';

test.describe.configure({ mode: 'serial' });

test('a manager hires, edits and removes a moderator', async ({ page }) => {
  await login(page, MANAGER, /\/manager$/);
  await expect(page.getByRole('heading', { name: 'Management' })).toBeVisible();

  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Moderators' }).click();
  await expect(page.getByRole('heading', { name: 'Moderators' })).toBeVisible();
  await expect(page.getByText('Oscar Moderator')).toBeVisible();

  // Hire
  await page.getByRole('button', { name: 'Hire a moderator' }).first().click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('First name').fill('Nora');
  await dialog.getByLabel('Last name').fill('Newhire');
  await dialog.getByLabel('E-mail').fill('e2e-nora@soulm.test');
  await dialog.getByLabel('Phone').fill('+90 555 000 0950');
  await dialog.getByLabel('Initial password').fill('E2e-Nora-Pass12');
  await dialog.getByRole('button', { name: 'Hire' }).click();
  await expect(dialog).toBeHidden();
  const nora = page.getByRole('listitem').filter({ hasText: 'Nora Newhire' });
  await expect(nora).toContainText('e2e-nora@soulm.test');

  // The same e-mail again is refused by the server (any account type, any letter case).
  await page.getByRole('button', { name: 'Hire a moderator' }).first().click();
  await dialog.getByLabel('First name').fill('Dupe');
  await dialog.getByLabel('Last name').fill('Address');
  await dialog.getByLabel('E-mail').fill('E2E-NORA@soulm.test');
  await dialog.getByLabel('Phone').fill('+905550000951');
  await dialog.getByLabel('Initial password').fill('E2e-Dupe-Pass123');
  await dialog.getByRole('button', { name: 'Hire' }).click();
  await expect(dialog.getByText(/already used by another account/)).toBeVisible();
  await dialog.getByRole('button', { name: 'Cancel' }).click();

  // Edit
  await nora.getByRole('button', { name: 'Edit' }).click();
  await expect(dialog.getByLabel('First name')).toHaveValue('Nora');
  await dialog.getByLabel('Last name').fill('Lead');
  await dialog.getByRole('button', { name: 'Save changes' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('listitem').filter({ hasText: 'Nora Lead' })).toBeVisible();

  // Remove
  await page.getByRole('listitem').filter({ hasText: 'Nora Lead' }).getByRole('button', { name: 'Remove' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Remove account' }).click();
  await expect(page.getByRole('listitem').filter({ hasText: 'Nora Lead' })).toHaveCount(0);

  // V20: all of it is in the staff history, and the reports open.
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Staff history' }).click();
  const entries = page.getByRole('listitem').filter({ hasText: /Nora/ });
  await expect(entries).toHaveText([/^Removed: Nora Lead/, /^Details changed: Nora Lead/, /^Hired: Nora Newhire/]);
  await expect(entries.first()).toContainText(`By ${MANAGER.name}`);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Reports' }).click();
  await expect(page.getByRole('heading', { name: 'How moderation keeps up' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Queues' }).getByRole('row')).toHaveCount(5);
});

test('a manager cannot remove themselves', async ({ page }) => {
  await login(page, MANAGER, /\/manager$/);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Managers' }).click();
  const me = page.getByRole('listitem').filter({ hasText: MANAGER.name });
  await expect(me).toBeVisible();
  await expect(me.getByRole('button', { name: 'Remove' })).toHaveCount(0);
});

test('a manager bans a member found in the people search, and the member is signed out', async ({ browser }) => {
  const memberContext = await browser.newContext();
  const memberPage = await memberContext.newPage();
  await login(memberPage, KEREM, /\/app\/discover$/);

  const managerContext = await browser.newContext();
  const page = await managerContext.newPage();
  await login(page, MANAGER, /\/manager$/);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'People' }).click();
  await page.getByLabel('Search by first or last name').fill('Kerem');
  await page.getByRole('button', { name: 'Search' }).click();
  const kerem = page.getByRole('listitem').filter({ hasText: KEREM.name });
  await expect(kerem.getByText('Approved')).toBeVisible();

  await kerem.getByRole('button', { name: 'Ban' }).click();
  await page.getByRole('dialog').getByRole('radio', { name: 'Spam or advertising' }).check();
  await page.getByRole('dialog').getByRole('button', { name: 'Ban' }).click();
  await expect(kerem.getByText('Banned')).toBeVisible();

  // The ban ends every session: the member's next request is refused and the app returns to login.
  await memberPage.goto('/app/likes');
  await expect(memberPage).toHaveURL(/\/login/);

  await memberContext.close();
  await managerContext.close();
});
