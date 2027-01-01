import { expect, test, type Page } from '@playwright/test';
import { AYLA, SELIN } from '../support/accounts';
import { login } from '../support/auth';

/**
 * V15 in two real browsers over the real WebSocket: a message edited or deleted by its sender changes on the other
 * member's open screen at once, survives a reload, and the other member gets no options on it. Emoji go through the
 * normal send. Runs after photo-moderation.e2e.ts (files run in name order), which leaves Ayla and Selin matched.
 */
test.describe.configure({ mode: 'serial' });

async function openChatWith(page: Page, name: string) {
  await page.goto('/app/matches');
  await page.getByRole('listitem').filter({ hasText: name }).getByRole('link', { name: 'Message' }).click();
  await expect(page.getByRole('textbox', { name: new RegExp(`Message to ${name}`) })).toBeVisible();
}

/**
 * Enter sends only once the chat socket is connected (until then the view says "Connecting…", Send is disabled and
 * Enter answers "not connected"). Wait for that like a person would: Firefox's handshake took about 2 s here.
 */
async function sendWithEnter(page: Page, box: ReturnType<Page['getByRole']>) {
  await expect(page.getByRole('button', { name: 'Send' })).toBeEnabled();
  await box.press('Enter');
}

test('an edit and a delete reach the other member at once and stay after a reload', async ({ browser }) => {
  test.slow();
  const ayla = await (await browser.newContext()).newPage();
  const selin = await (await browser.newContext()).newPage();
  await login(ayla, AYLA, /\/app\/discover$/);
  await login(selin, SELIN, /\/app\/discover$/);
  await openChatWith(ayla, SELIN.firstName);
  await openChatWith(selin, AYLA.firstName);

  const box = ayla.getByRole('textbox', { name: new RegExp(`Message to ${SELIN.firstName}`) });
  await box.fill('Shall we meet at 7?');
  await sendWithEnter(ayla, box);
  const original = selin.getByRole('log').getByText('Shall we meet at 7?');
  await expect(original).toBeVisible();
  await expect(selin.getByRole('log').getByRole('button', { name: 'Message options' })).toHaveCount(0); // not hers

  // Ayla edits it: Selin's screen changes without a reload.
  const mine = ayla.getByRole('log').getByRole('listitem').filter({ hasText: 'Shall we meet at 7?' });
  await mine.getByRole('button', { name: 'Message options' }).click();
  await mine.getByRole('button', { name: 'Edit' }).click();
  await expect(box).toHaveValue('Shall we meet at 7?');
  await box.fill('Shall we meet at 8?');
  await ayla.getByRole('button', { name: 'Save' }).click();
  await expect(selin.getByRole('log').getByText('Shall we meet at 8?')).toBeVisible();
  await expect(original).toHaveCount(0);
  await expect(selin.getByRole('log').getByRole('listitem').filter({ hasText: 'Shall we meet at 8?' })).toContainText('Edited');

  // Ayla adds an emoji from the picker and sends it.
  await box.fill('See you ');
  await ayla.getByRole('button', { name: 'Add emoji' }).click();
  await ayla.getByRole('searchbox', { name: 'Search emoji' }).fill('red heart');
  await ayla.getByRole('dialog', { name: 'Emoji' }).getByRole('button', { name: 'red heart' }).click();
  await ayla.keyboard.press('Escape');
  await expect(box).toHaveValue('See you \u2764\uFE0F');
  await ayla.getByRole('button', { name: 'Send' }).click();
  await expect(selin.getByRole('log').getByText('See you \u2764\uFE0F')).toBeVisible();

  // Ayla deletes the edited message: gone on Selin's screen at once, and after a reload.
  const edited = ayla.getByRole('log').getByRole('listitem').filter({ hasText: 'Shall we meet at 8?' });
  await edited.getByRole('button', { name: 'Message options' }).click();
  await edited.getByRole('button', { name: 'Delete' }).click();
  await ayla.getByRole('dialog', { name: 'Delete this message?' }).getByRole('button', { name: 'Delete' }).click();
  await expect(selin.getByRole('log').getByText('This message was deleted')).toBeVisible();
  await expect(selin.getByRole('log').getByText('Shall we meet at 8?')).toHaveCount(0);

  await selin.reload();
  await expect(selin.getByRole('log').getByText('This message was deleted')).toBeVisible();
  await expect(selin.getByRole('log').getByText('Shall we meet at 8?')).toHaveCount(0);
  await expect(selin.getByRole('log').getByText('See you \u2764\uFE0F')).toBeVisible();
});

test('the emoji picker and the delete confirmation work from the keyboard alone', async ({ page }) => {
  await login(page, AYLA, /\/app\/discover$/);
  await openChatWith(page, SELIN.firstName);
  const box = page.getByRole('textbox', { name: new RegExp(`Message to ${SELIN.firstName}`) });
  await box.fill('Hello ');

  // Open with Enter: the search field takes the focus; Tab enters the grid (one tab stop), arrows move in it.
  const toggle = page.getByRole('button', { name: 'Add emoji' });
  await toggle.focus();
  await page.keyboard.press('Enter');
  const picker = page.getByRole('dialog', { name: 'Emoji' });
  await expect(picker.getByRole('searchbox', { name: 'Search emoji' })).toBeFocused();
  await page.keyboard.type('grinning face');
  const first = picker.getByRole('button', { name: 'grinning face', exact: true });
  await expect(first).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(first).toBeFocused();
  await page.keyboard.press('ArrowRight');
  await expect(first).not.toBeFocused();
  await page.keyboard.press('ArrowLeft');
  await expect(first).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(box).toHaveValue('Hello \u{1F600}');

  // Escape closes the picker and gives the focus back to its button.
  await page.keyboard.press('Escape');
  await expect(picker).toBeHidden();
  await expect(toggle).toBeFocused();

  await sendWithEnter(page, box);
  const sent = page.getByRole('log').getByRole('listitem').filter({ hasText: 'Hello \u{1F600}' });
  await expect(sent).toBeVisible();

  // The delete confirmation is a modal dialog: Escape cancels it and nothing is deleted.
  await sent.getByRole('button', { name: 'Message options' }).click();
  await sent.getByRole('button', { name: 'Delete' }).click();
  const confirm = page.getByRole('dialog', { name: 'Delete this message?' });
  await expect(confirm).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(confirm).toBeHidden();
  await expect(sent).toBeVisible();
  await expect(page.getByRole('log').getByText('This message was deleted')).toHaveCount(1); // only the earlier one
});
