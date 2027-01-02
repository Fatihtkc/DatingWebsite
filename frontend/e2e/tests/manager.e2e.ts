import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';
import { KEREM, MANAGER } from '../support/accounts';
import { login, waitForLoginSlot } from '../support/auth';
import { latestMailText } from '../support/mailpit';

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
  await expect(page.getByRole('region', { name: 'Queues' }).getByRole('row')).toHaveCount(6);
});

test('a manager cannot remove themselves', async ({ page }) => {
  await login(page, MANAGER, /\/manager$/);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Managers' }).click();
  const me = page.getByRole('listitem').filter({ hasText: MANAGER.name });
  await expect(me).toBeVisible();
  await expect(me.getByRole('button', { name: 'Remove' })).toHaveCount(0);
});

test('a manager bans a member, who is signed out, appeals, and is let in again', async ({ browser }) => {
  test.setTimeout(180_000); // four logins under the limit of five per minute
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

  await waitForLoginSlot();
  await memberPage.getByLabel('Email address').fill(KEREM.email);
  await memberPage.getByLabel('Password', { exact: true }).fill(KEREM.password);
  await memberPage.getByRole('button', { name: 'Log in' }).click();
  await memberPage.getByLabel('Your message').fill('I only shared my own concert.');
  await memberPage.getByRole('button', { name: 'Send the appeal' }).click();
  await expect(memberPage.getByText(/email you the decision/)).toBeVisible();

  const decided = new Date();
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Ban appeals' }).click();
  await expect(page.getByText('I only shared my own concert.')).toBeVisible();
  await page.getByRole('button', { name: 'Lift the ban' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Lift the ban' }).click();
  await expect(page.getByText('No open appeals')).toBeVisible();
  expect(await latestMailText(KEREM.email, decided)).toContain('lifted the suspension');

  // Back in, the member takes a copy of everything stored about them.
  // login() opens /login by its address: a new visit in Firefox (Discover), a reload in the others (the page they were on).
  await login(memberPage, KEREM, /\/app\/(likes|discover)$/);
  await memberPage.goto('/app/settings');
  await memberPage.getByLabel('Password to download').fill(KEREM.password);
  const download = memberPage.waitForEvent('download');
  await memberPage.getByRole('button', { name: 'Download my data' }).click();
  const file = await download;
  expect(file.suggestedFilename()).toBe('soulm-data.zip');
  expect(readFileSync(await file.path()).subarray(0, 2).toString()).toBe('PK');

  await memberContext.close();
  await managerContext.close();
});
