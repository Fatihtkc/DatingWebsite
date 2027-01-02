import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { expect, type Page } from '@playwright/test';
import type { Account } from './accounts';
import { completeLoginSteps } from './totp.mjs';

/**
 * The backend allows 5 logins per minute per IP, and every browser here is 127.0.0.1. The log of recent logins
 * is kept in a file (e2e/.run/logins.json), not in memory: Playwright loads each test file afresh, so a module
 * variable would forget the logins of the previous file and the next file could hit 429.
 */
const LOG = new URL('../.run/logins.json', import.meta.url);
const LIMIT = 5;
const WINDOW_MS = 62_000;

function readLog(): number[] {
  try {
    return (JSON.parse(readFileSync(LOG, 'utf-8')) as number[]).filter((at) => Date.now() - at < WINDOW_MS);
  } catch {
    return [];
  }
}

export async function waitForLoginSlot(): Promise<void> {
  let recent = readLog();
  if (recent.length >= LIMIT) {
    await new Promise((resolve) => setTimeout(resolve, WINDOW_MS - (Date.now() - recent[0]!)));
    recent = readLog();
  }
  mkdirSync(new URL('.', LOG), { recursive: true });
  writeFileSync(LOG, JSON.stringify([...recent, Date.now()]));
}

export async function login(page: Page, account: Account, expectedPath: RegExp): Promise<void> {
  await waitForLoginSlot();
  await page.goto('/login');
  await page.getByLabel('Email address').fill(account.email);
  await page.getByLabel('Password', { exact: true }).fill(account.password);
  await page.getByRole('button', { name: /log in/i }).click();
  await completeLoginSteps(page, account.email);
  await expect(page).toHaveURL(expectedPath);
}
