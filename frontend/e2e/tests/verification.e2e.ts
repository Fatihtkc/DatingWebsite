import { expect, test, type Page } from '@playwright/test';
import { DENIZ, MODERATOR } from '../support/accounts';
import { login } from '../support/auth';
import { testPng } from '../support/png';

/**
 * V19: a member proves that the photos are theirs. The server asks for a pose, the page takes a selfie, a moderator
 * compares it with the photos, and the badge appears. Runs last (the file order): Deniz gets an approved photo here.
 */

/** Headless browsers have no camera: a moving drawing stands in for one, so the page's own video path runs. */
async function fakeCamera(page: Page) {
  await page.addInitScript(() => {
    navigator.mediaDevices.getUserMedia = async () => {
      const canvas = document.createElement('canvas');
      canvas.width = 640;
      canvas.height = 480;
      const context = canvas.getContext('2d')!;
      let hue = 0;
      setInterval(() => {
        context.fillStyle = `hsl(${(hue += 5)} 70% 50%)`;
        context.fillRect(0, 0, 640, 480);
      }, 50);
      return canvas.captureStream(20);
    };
  });
}

test('a selfie in the asked pose, compared by a moderator, gives the verified badge', async ({ browser, browserName }) => {
  test.slow(); // paced logins
  const memberContext = await browser.newContext();
  const member = await memberContext.newPage();
  if (browserName === 'chromium') await fakeCamera(member);
  await login(member, DENIZ, /\/app\/discover$/);
  await member.goto('/app/settings/profile');
  await member.locator('input[type="file"]').setInputFiles({ name: 'me.png', mimeType: 'image/png', buffer: testPng(400, 400, [90, 60, 140]) });
  await member.getByRole('button', { name: 'Add photo', exact: true }).click();
  await expect(member.getByText('1 photo was added.')).toBeVisible();

  // Nothing to compare with until a photo is approved.
  await member.goto('/app/profile');
  await member.getByRole('button', { name: 'Verify my profile' }).click();
  await expect(member.getByRole('alert')).toBeVisible();

  const moderatorContext = await browser.newContext();
  const moderator = await moderatorContext.newPage();
  await login(moderator, MODERATOR, /\/moderator$/);
  const nav = moderator.getByRole('navigation', { name: 'Main' });
  await nav.getByRole('link', { name: 'Photos', exact: true }).click();
  const photo = moderator.getByRole('listitem').filter({ hasText: DENIZ.firstName });
  await expect(photo.first()).toBeVisible();
  const waiting = await photo.count(); // other tests may have left photos of Deniz in the queue
  await photo.first().getByRole('button', { name: 'Approve' }).click();
  await moderator.getByRole('dialog').getByRole('button', { name: 'Approve' }).click();
  await expect(photo).toHaveCount(waiting - 1);

  await member.getByRole('button', { name: 'Verify my profile' }).click();
  await expect(member.getByText('this pose is valid for 15 minutes')).toBeVisible();
  if (browserName === 'chromium') {
    await member.getByRole('button', { name: 'Open the camera' }).click();
    const video = member.getByLabel('Camera preview');
    await expect.poll(() => video.evaluate((node) => (node as HTMLVideoElement).videoWidth)).toBe(640);
    await member.getByRole('button', { name: 'Take the photo' }).click();
  } else {
    // No camera there: the page offers a file instead.
    await member.getByRole('button', { name: 'Open the camera' }).click({ timeout: 3000 }).catch(() => undefined);
    await member.getByLabel('Choose a photo').setInputFiles({ name: 'selfie.png', mimeType: 'image/png', buffer: testPng(640, 480) });
  }
  await expect(member.getByRole('img', { name: 'Your selfie' })).toBeVisible();
  await member.getByRole('button', { name: 'Send this selfie' }).click();
  await expect(member.getByText('A moderator will compare your selfie')).toBeVisible();

  await nav.getByRole('link', { name: 'Verifications' }).click();
  const row = moderator.locator('main').getByRole('listitem').filter({ hasText: DENIZ.firstName });
  const selfie = row.getByRole('img', { name: `Selfie of ${DENIZ.firstName}` });
  await expect.poll(() => selfie.evaluate((node) => (node instanceof HTMLImageElement ? node.naturalWidth : 0))).toBeGreaterThan(0);
  await row.getByRole('button', { name: 'Same person, verify' }).click();
  await expect(moderator.getByText('Nobody is waiting')).toBeVisible();

  await member.goto('/app/profile');
  await expect(member.getByText('Your photos are confirmed.')).toBeVisible();
  await member.goto('/app/notifications');
  await expect(member.getByRole('link', { name: 'Open my profile' }).first()).toBeVisible();

  await memberContext.close();
  await moderatorContext.close();
});
