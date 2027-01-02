import { expect, test } from '@playwright/test';
import { AYLA, DENIZ } from '../support/accounts';
import { login } from '../support/auth';
import { likeOnDiscover } from '../support/discover';
import { resetLink, verificationCode } from '../support/mailpit';
import { testPng } from '../support/png';

test.describe.configure({ mode: 'serial' });

const ECE = { email: 'e2e-ece@soulm.test', username: 'ece_e2e', password: 'E2e-Ece-Pass123', newPassword: 'E2e-Ece-Pass456' };

test('a new member signs up with the e-mail code, shares a location and uploads a photo', async ({ page }) => {
  await page.goto('/signup');
  await page.getByLabel('First name').fill('Ece');
  await page.getByLabel('Last name').fill('Arslan');
  await page.getByLabel('Username').fill(ECE.username);
  await page.getByLabel('Email address', { exact: true }).fill(ECE.email);
  await page.getByLabel('Confirm email address').fill(ECE.email);
  await page.getByLabel('Date of birth').fill('1996-08-14');
  await page.getByLabel('Password', { exact: true }).fill(ECE.password);
  await page.getByLabel('Confirm password').fill(ECE.password);
  const sent = new Date(Date.now() - 1000);
  await page.getByRole('button', { name: 'Continue' }).click();

  await page.getByLabel('Verification code').fill(await verificationCode(ECE.email, sent));
  await page.getByRole('button', { name: 'Verify email' }).click();

  await page.getByLabel('Gender').selectOption({ label: 'Woman' });
  await page.getByRole('button', { name: 'Share my location' }).click();
  await expect(page.getByText(/Location saved/)).toBeVisible();
  await page.getByRole('button', { name: 'Create my account' }).click();

  await page.locator('input[type="file"]').setInputFiles({ name: 'ece.png', mimeType: 'image/png', buffer: testPng() });
  await page.getByRole('button', { name: 'Upload photos' }).click();
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page).toHaveURL(/\/app/);

  // Uploaded photos wait for a moderator (in this stack the automatic check is unavailable).
  await page.goto('/app/profile');
  await expect(page.getByRole('status').getByText('Under review')).toBeVisible();
});

test('two members like each other, match and chat in real time', async ({ browser }) => {
  const aylaContext = await browser.newContext();
  const ayla = await aylaContext.newPage();
  await login(ayla, AYLA, /\/app\/discover$/);
  // A pass is kept on the server (gone after a reload) and can be undone.
  const first = await ayla.getByRole('article').getByRole('heading', { level: 2 }).innerText();
  await ayla.getByRole('button', { name: 'Pass' }).click();
  await expect(ayla.getByRole('heading', { level: 2, name: first })).toHaveCount(0);
  const undone = ayla.waitForResponse((response) => response.request().method() === 'DELETE' && response.url().endsWith('/pass'));
  await ayla.getByRole('button', { name: 'Undo' }).click();
  expect((await undone).status()).toBe(204);
  await ayla.reload();
  await expect(ayla.getByRole('article').getByRole('heading', { level: 2, name: first })).toBeVisible();

  await likeOnDiscover(ayla, DENIZ.firstName);

  const denizContext = await browser.newContext();
  const deniz = await denizContext.newPage();
  await login(deniz, DENIZ, /\/app\/discover$/);
  await likeOnDiscover(deniz, AYLA.firstName);
  await expect(deniz.getByText(/It.s a match|You matched/i)).toBeVisible();

  // Both open the conversation; a message from one appears for the other without reloading.
  await deniz.goto('/app/matches');
  await deniz.getByRole('listitem').filter({ hasText: AYLA.firstName }).getByRole('link', { name: 'Message' }).click();
  await ayla.goto('/app/matches');
  await ayla.getByRole('listitem').filter({ hasText: DENIZ.firstName }).getByRole('link', { name: 'Message' }).click();

  await expect(deniz.getByRole('textbox', { name: new RegExp(`Message to ${AYLA.firstName}`) })).toBeVisible();
  await deniz.getByRole('textbox', { name: new RegExp(`Message to ${AYLA.firstName}`) }).fill('Hi Ayla, coffee this weekend?');
  await deniz.getByRole('button', { name: 'Send' }).click();
  await expect(ayla.getByRole('log').getByText('Hi Ayla, coffee this weekend?')).toBeVisible();

  await ayla.getByRole('textbox', { name: new RegExp(`Message to ${DENIZ.firstName}`) }).fill('Sounds great!');
  await ayla.getByRole('textbox', { name: new RegExp(`Message to ${DENIZ.firstName}`) }).press('Enter');
  await expect(deniz.getByRole('log').getByText('Sounds great!')).toBeVisible();

  // Blocking ends it for both: the other side's open chat says so (CONVERSATION_DELETED over STOMP).
  await deniz.getByRole('button', { name: 'Block' }).click();
  await deniz.getByRole('dialog').getByRole('button', { name: /^Block/ }).click();
  await expect(ayla.getByText('This conversation is no longer available')).toBeVisible();

  await aylaContext.close();
  await denizContext.close();
});

test('a member resets a forgotten password from the e-mailed link', async ({ page }) => {
  await page.goto('/forgot-password');
  await page.getByLabel('Email address').fill(ECE.email);
  const sent = new Date(Date.now() - 1000);
  await page.getByRole('button', { name: /send|reset/i }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();

  const link = new URL(await resetLink(ECE.email, sent));
  // S9: the token is in the fragment (#token=); open exactly what the mail contains.
  await page.goto(`${link.pathname}${link.search}${link.hash}`);
  await expect(page.getByLabel('New password', { exact: true })).toBeVisible();
  await page.getByLabel('New password', { exact: true }).fill(ECE.newPassword);
  await page.getByLabel('Confirm new password').fill(ECE.newPassword);
  await page.getByRole('button', { name: 'Update password' }).click();
  await expect(page.getByRole('heading', { name: 'Password updated' })).toBeVisible();

  await login(page, { email: ECE.email, password: ECE.newPassword }, /\/app/);
});
