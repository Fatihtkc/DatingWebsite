/**
 * Web push with the REAL Firebase and a real browser. Needs the Firebase stack (npm run e2e:up:push), the seven
 * VITE_FIREBASE_* values and an installed Chrome: Playwright's own Chromium cannot receive FCM pushes. Chrome opens
 * visibly with a temporary profile; the personal profile is never used.
 *
 *   node e2e/tools/push-check.mjs            (or: ... msedge)
 *
 * No token, code or key is printed. What it cannot see is the operating system's own notification window; it reads
 * the notifications the service worker shows instead. docs/web-push-manual-test.md lists the rest.
 */
import { execFileSync, spawn } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium } from '@playwright/test';

const SITE = 'http://localhost:3000';
const PASSWORD = 'E2e-Member-Pass1';
const profile = mkdtempSync(join(tmpdir(), 'soulm-push-'));
let failures = 0;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function step(name, action) {
  const started = Date.now();
  try {
    const note = await action();
    console.log(`  ok    ${name} (${((Date.now() - started) / 1000).toFixed(1)} s)${note ? `: ${note}` : ''}`);
  } catch (error) {
    failures += 1;
    console.log(`  FAIL  ${name}: ${String(error.message).split('\n')[0]}`);
  }
}

async function until(what, probe, ms = 25_000) {
  const end = Date.now() + ms;
  for (;;) {
    const value = await probe();
    if (value) return value;
    if (Date.now() > end) throw new Error(`timed out waiting for ${what}`);
    await sleep(400);
  }
}

const sql = (query) => execFileSync('docker', ['exec', 'soulm-e2e-mysql', 'sh', '-c', `MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N soulm_e2e -e "${query}"`], { encoding: 'utf-8' }).trim();
const devicesOf = (email) => Number(sql(`SELECT COUNT(*) FROM push_devices d JOIN users u ON u.id = d.user_id WHERE u.email = '${email}'`));

async function api(path, { method = 'GET', token, body } = {}) {
  const response = await fetch(`http://localhost:8080${path}`, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!response.ok) throw new Error(`${method} ${path} answered ${response.status}`);
  const text = await response.text();
  return text ? JSON.parse(text) : null;
}

/** Titles the service worker shows right now (then closed, so the next step starts clean). */
async function shown(worker) {
  return worker.evaluate(async () => {
    const list = await self.registration.getNotifications();
    const titles = list.map((entry) => `${entry.title} / ${entry.body}`);
    for (const entry of list) entry.close();
    return titles;
  });
}

const dev = await fetch(SITE).then(() => null, () => spawn('npm run dev', { shell: true, stdio: 'ignore' }));
await until('the dev server', () => fetch(SITE).then(() => true, () => false));

const context = await chromium.launchPersistentContext(profile, { channel: process.argv[2] ?? 'chrome', headless: false });
await context.grantPermissions(['notifications'], { origin: SITE });
const page = context.pages()[0] ?? (await context.newPage());
// Playwright makes every open page count as focused, so "in the background" here means: no SoulM page is open.
const leave = () => page.goto('about:blank');

try {
  const deniz = await api('/api/auth/login', { method: 'POST', body: { email: 'e2e-deniz@soulm.test', password: PASSWORD } });
  const aylaId = Number(sql("SELECT id FROM users WHERE email = 'e2e-ayla@soulm.test'"));
  const like = () => api(`/api/likes/users/${aylaId}/like`, { method: 'POST', token: deniz.token });
  const unlike = async () => {
    const likes = await api('/api/likes/mylikes', { token: deniz.token });
    for (const entry of likes.content) await api(`/api/likes/${entry.id}`, { method: 'DELETE', token: deniz.token });
  };

  await unlike(); // left over from an earlier run
  await page.goto(`${SITE}/login`);
  await page.getByLabel('Email address').fill('e2e-ayla@soulm.test');
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: /log in/i }).click();
  await page.waitForURL(/\/app\/discover$/);
  await page.goto(`${SITE}/app/settings`);

  const answers = [];
  page.on('response', (response) => {
    if (response.url().includes('/fcm-token') && response.request().method() !== 'OPTIONS') answers.push({ status: response.status(), at: Date.now() });
  });
  let worker;

  await step('turning push on: real token, code pushed to this browser, device registered', async () => {
    await page.getByRole('button', { name: 'Turn on notifications' }).click();
    await page.getByRole('button', { name: 'Turn off on this device' }).waitFor({ timeout: 40_000 });
    if (devicesOf('e2e-ayla@soulm.test') !== 1) throw new Error('no device row');
    worker = context.serviceWorkers().find((entry) => entry.url().endsWith('/firebase-messaging-sw.js'));
    if (!worker) throw new Error('the push service worker is not running');
    const [, asked, confirmed] = answers;
    return `answers ${answers.map((entry) => entry.status).join(', ')}; the code took ${((confirmed.at - asked.at) / 1000).toFixed(1)} s`;
  });
  await step('with no SoulM page open a like shows a system notification', async () => {
    await leave();
    await like();
    return (await until('the notification', async () => { const list = await shown(worker); return list.length ? list : null; })).join('; ');
  });
  await step('with SoulM in front it shows inside the app, with no system notification', async () => {
    await unlike();
    await page.goto(`${SITE}/app/settings`);
    await page.getByRole('button', { name: 'Turn off on this device' }).waitFor();
    if (await page.locator('.push-toast').count()) throw new Error('an older notice was still on screen');
    await like();
    await page.locator('.push-toast').first().waitFor({ timeout: 25_000 });
    const list = await shown(worker);
    if (list.length) throw new Error(`a system notification was shown too: ${list.join('; ')}`);
  });
  await step('turning push off removes the device and stops the pushes', async () => {
    await page.getByRole('button', { name: 'Turn off on this device' }).click();
    await page.getByRole('button', { name: 'Turn on notifications' }).waitFor();
    if (devicesOf('e2e-ayla@soulm.test') !== 0) throw new Error('the device row is still there');
    await unlike();
    await leave();
    await like();
    await sleep(8_000);
    const list = await shown(worker);
    if (list.length) throw new Error(`still received: ${list.join('; ')}`);
  });
} finally {
  await context.close();
  if (dev) spawn('taskkill', ['/pid', String(dev.pid), '/t', '/f'], { stdio: 'ignore' });
  await sleep(500);
  try { rmSync(profile, { recursive: true, force: true }); } catch { /* Chrome may hold a file for a moment */ }
}
console.log(failures ? `${failures} step(s) failed.` : 'Real Firebase push works in this browser.');
process.exit(failures ? 1 : 0);
