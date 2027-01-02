import { expect, test } from '@playwright/test';
import { SELIN } from '../support/accounts';
import { waitForLoginSlot } from '../support/auth';
import { latestMailText } from '../support/mailpit';

test('a member uses SoulM in their own language, and gets e-mail in it', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('combobox', { name: 'Language' }).selectOption('Deutsch');
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Finde jemanden in der Nähe');
  await expect(page.locator('html')).toHaveAttribute('lang', 'de');

  // The choice is kept, and the server's answers are translated too.
  await page.goto('/login');
  await waitForLoginSlot();
  await page.getByLabel('E-Mail-Adresse').fill(SELIN.email);
  await page.getByLabel('Passwort', { exact: true }).fill('Wrong-Password-1');
  await page.getByRole('button', { name: 'Anmelden' }).click();
  await expect(page.getByText('E-Mail-Adresse und Passwort passen nicht zusammen.')).toBeVisible();

  await waitForLoginSlot();
  await page.getByLabel('Passwort', { exact: true }).fill(SELIN.password);
  await page.getByRole('button', { name: 'Anmelden' }).click();
  await expect(page.getByRole('navigation').getByRole('link', { name: 'Entdecken' }).first()).toBeVisible();

  // Changing it in the settings keeps the session.
  await page.goto('/app/settings');
  await page.getByRole('combobox', { name: 'Sprache' }).selectOption('Türkçe');
  await expect(page.getByRole('heading', { level: 1, name: 'Ayarlar' })).toBeVisible();

  const asked = new Date();
  await page.getByRole('button', { name: 'Çıkış yap' }).click();
  await page.goto('/forgot-password');
  await page.getByLabel('E-posta adresi').fill(SELIN.email);
  await page.getByRole('button', { name: 'Yenileme bağlantısı gönder' }).click();
  await expect(page.getByRole('heading', { name: 'E-postanı kontrol et' })).toBeVisible();
  expect(await latestMailText(SELIN.email, asked)).toMatch(/parola/i);
});
