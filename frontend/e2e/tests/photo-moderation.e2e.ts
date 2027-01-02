import { expect, test, type Page } from '@playwright/test';
import { AYLA, DENIZ, MANAGER, MODERATOR, SELIN } from '../support/accounts';
import { login } from '../support/auth';
import { testPng } from '../support/png';

/**
 * V14 (2026-12-21) in a real browser on the isolated stack, with the manual moderation provider (no AWS):
 * only moderators decide on profile photos and every decision is in the history; chat photos are sent without
 * review, their recipient can report them, and moderators handle such reports under their own heading.
 */
test.describe.configure({ mode: 'serial' });

async function addPhoto(page: Page, name: string, colour: [number, number, number]) {
  await page.goto('/app/settings/profile');
  await page.locator('input[type="file"]').setInputFiles({ name, mimeType: 'image/png', buffer: testPng(400, 400, colour) });
  await page.getByRole('button', { name: 'Add photo', exact: true }).click();
  await expect(page.getByText('1 photo was added.')).toBeVisible();
}

test('only a moderator decides on a photo, and the decision is in the history', async ({ browser }) => {
  test.slow(); // three accounts sign in, paced under the backend's login limit (e2e/support/auth.ts)
  const memberContext = await browser.newContext();
  const member = await memberContext.newPage();
  await login(member, DENIZ, /\/app\/discover$/);
  await addPhoto(member, 'deniz.png', [40, 90, 160]);
  await member.goto('/app/profile');
  await expect(member.getByRole('status').getByText('Under review')).toBeVisible();

  // A manager sees the queue but cannot decide.
  const managerContext = await browser.newContext();
  const manager = await managerContext.newPage();
  await login(manager, MANAGER, /\/manager$/);
  await manager.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Photos', exact: true }).click();
  const managerRow = manager.getByRole('listitem').filter({ hasText: DENIZ.firstName }).first();
  await expect(managerRow).toBeVisible();
  await expect(managerRow.getByRole('button', { name: 'Approve' })).toHaveCount(0);
  await expect(managerRow.getByRole('button', { name: 'Reject' })).toHaveCount(0);
  await expect(manager.getByText('Approving and rejecting photos is done by a moderator.')).toBeVisible();

  // A moderator rejects it; it leaves the queue and enters the history with the moderator's name.
  const moderatorContext = await browser.newContext();
  const moderator = await moderatorContext.newPage();
  await login(moderator, MODERATOR, /\/moderator$/);
  await moderator.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Photos', exact: true }).click();
  const row = moderator.getByRole('listitem').filter({ hasText: DENIZ.firstName }).first();
  await row.getByRole('button', { name: 'Reject' }).click();
  await moderator.getByRole('dialog').getByRole('radio', { name: 'Face not clearly visible' }).check();
  await moderator.getByRole('dialog').getByRole('button', { name: 'Reject' }).click();
  await expect(moderator.getByRole('listitem').filter({ hasText: DENIZ.firstName })).toHaveCount(0);

  await moderator.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Photo history' }).click();
  const entry = moderator.getByRole('listitem').filter({ hasText: DENIZ.firstName }).first();
  await expect(entry.getByText('Rejected', { exact: true })).toBeVisible();
  await expect(entry.getByText(new RegExp(`By ${MODERATOR.name} \\(moderator #\\d+\\)`))).toBeVisible();

  // The manager reads the same history; the member sees the rejection.
  await manager.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Photo history' }).click();
  await expect(manager.getByRole('listitem').filter({ hasText: DENIZ.firstName }).first().getByText('Rejected', { exact: true })).toBeVisible();
  await member.reload();
  await expect(member.getByText(/1 photo was not accepted and removed/)).toBeVisible();

  // V17: the reason reaches the member, who deletes the rejected entry.
  await member.goto('/app/notifications');
  await expect(member.getByText("Your face isn't clearly visible.")).toBeVisible();
  await member.getByRole('link', { name: 'Open my photos' }).first().click();
  const rejected = member.getByRole('listitem').filter({ hasText: 'Face not clearly visible' });
  await rejected.getByRole('button', { name: /^Delete photo/ }).click();
  await member.getByRole('dialog').getByRole('button', { name: 'Delete photo' }).click();
  await expect(rejected).toHaveCount(0);

  await memberContext.close();
  await managerContext.close();
  await moderatorContext.close();
});

async function likeOnDiscover(page: Page, name: string) {
  await page.goto('/app/discover');
  // Who comes first is the server's choice: pass on the others until the wanted person is shown.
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

test('a chat photo is sent without review, reported by its recipient and handled by a moderator', async ({ browser }) => {
  test.slow(); // three accounts sign in, paced under the backend's login limit (e2e/support/auth.ts)
  const moderatorContext = await browser.newContext();
  const moderator = await moderatorContext.newPage();
  await login(moderator, MODERATOR, /\/moderator$/);
  // Selin starts unapproved in the seed (another spec may have approved her already).
  await moderator.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Awaiting approval' }).click();
  const waiting = moderator.getByRole('listitem').filter({ hasText: SELIN.name });
  await expect(moderator.getByRole('heading', { level: 1 })).toBeVisible();
  if ((await waiting.count()) > 0) {
    await waiting.getByRole('button', { name: 'Approve' }).click();
    await moderator.getByRole('dialog').getByRole('button', { name: 'Approve' }).click();
    await expect(waiting).toHaveCount(0);
  }

  const aylaContext = await browser.newContext();
  const ayla = await aylaContext.newPage();
  await login(ayla, AYLA, /\/app\/discover$/);
  await likeOnDiscover(ayla, SELIN.firstName);

  const selinContext = await browser.newContext();
  const selin = await selinContext.newPage();
  await login(selin, SELIN, /\/app\/discover$/);
  await likeOnDiscover(selin, AYLA.firstName);
  await expect(selin.getByText(/It.s a match|You matched/i)).toBeVisible();

  // Ayla sends a photo: with manual moderation it goes through at once (no review queue).
  await ayla.goto('/app/matches');
  await ayla.getByRole('listitem').filter({ hasText: SELIN.firstName }).getByRole('link', { name: 'Message' }).click();
  await expect(ayla.getByRole('textbox', { name: new RegExp(`Message to ${SELIN.firstName}`) })).toBeVisible();
  await ayla.getByTestId('chat-photo-input').setInputFiles({ name: 'beach.png', mimeType: 'image/png', buffer: testPng(360, 360, [230, 170, 60]) });
  await expect(ayla.getByRole('log').getByRole('img', { name: 'Photo in the conversation' })).toBeVisible();
  await expect(ayla.getByRole('log').getByRole('button', { name: 'Report photo' })).toHaveCount(0); // not one's own

  // Selin receives it and reports it.
  await selin.goto('/app/matches');
  await selin.getByRole('listitem').filter({ hasText: AYLA.firstName }).getByRole('link', { name: 'Message' }).click();
  await expect(selin.getByRole('log').getByRole('img', { name: 'Photo in the conversation' })).toBeVisible();
  await selin.getByRole('log').getByRole('button', { name: 'Report photo' }).click();
  const dialog = selin.getByRole('dialog', { name: 'Report this photo' });
  await dialog.getByLabel(/What is wrong with it/).fill('I did not want to receive this.');
  await dialog.getByRole('button', { name: 'Report photo' }).click();
  await expect(dialog.getByText('Thank you. A moderator will look at this photo.')).toBeVisible();

  // The moderator finds it under chat photos, sees the photo and bans the sender.
  await moderator.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Complaints' }).click();
  await moderator.getByRole('button', { name: 'Chat photos' }).click();
  await expect(moderator.getByRole('heading', { level: 2, name: 'Reported chat photos' })).toBeVisible();
  const report = moderator.getByRole('listitem').filter({ hasText: 'a chat photo from' }).filter({ hasText: AYLA.firstName }).first();
  await expect(report).toBeVisible();
  await report.getByRole('link', { name: 'Open' }).click();
  await expect(moderator.getByRole('heading', { name: 'Reported photo' })).toBeVisible();
  await expect(moderator.getByRole('img', { name: 'The reported chat photo' })).toBeVisible();
  await expect(moderator.getByText('I did not want to receive this.')).toBeVisible();
  await moderator.getByRole('button', { name: 'Ban', exact: true }).click();
  await moderator.getByRole('dialog').getByRole('radio', { name: 'Inappropriate photos or messages' }).check();
  await moderator.getByRole('dialog').getByRole('button', { name: 'Ban', exact: true }).click();
  await expect(moderator.getByText('Banned', { exact: true }).first()).toBeVisible();

  // Lift the ban again: other specs sign in as this seeded member, and their order is not fixed.
  await moderator.getByRole('button', { name: 'Lift ban', exact: true }).click();
  await moderator.getByRole('dialog').getByRole('button', { name: 'Lift ban', exact: true }).click();
  await expect(moderator.getByText('Banned', { exact: true })).toHaveCount(0);

  await aylaContext.close();
  await selinContext.close();
  await moderatorContext.close();
});
