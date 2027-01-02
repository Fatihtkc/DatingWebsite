// Captures the main screens (desktop, tablet and phone) from the running E2E stack into e2e/.run/screens/<label>/,
// and reports horizontal overflow and page errors for each. Run the E2E suite first if you want an open chat:
// its photo-moderation test leaves Ayla with a conversation.
// Usage: node e2e/tools/screens.mjs <label> [en|tr|de|es|fr]   (needs: stack.ps1 up, and the Vite dev server on :3000)
import { completeLoginSteps } from '../support/totp.mjs';
import { chromium, devices } from '@playwright/test';
import { mkdirSync } from 'node:fs';

const label = process.argv[2] ?? 'current';
const language = process.argv[3] ?? 'en';
const out = new URL(`../.run/screens/${label}/`, import.meta.url);
mkdirSync(out, { recursive: true });
const base = 'http://localhost:3000';
const ctxOptions = { locale: 'en-GB', geolocation: { latitude: 41.0082, longitude: 28.9784 }, permissions: ['geolocation'] };
const problems = [];
let lastLogin = 0;

async function login(page, email, password) {
  // The backend allows 5 logins per minute per address: keep 13 s between them.
  const wait = lastLogin + 13_000 - Date.now();
  if (wait > 0) await page.waitForTimeout(wait);
  lastLogin = Date.now();
  await page.goto(`${base}/login`);
  await page.getByLabel('Email address').fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: /log in/i }).click();
  await completeLoginSteps(page, email);
  await page.waitForURL((url) => !url.pathname.startsWith('/login'));
  await useLanguage(page);
}

async function useLanguage(page) {
  await page.evaluate((code) => localStorage.setItem('soulm.language', code), language);
}

function watch(page, kind) {
  page.on('pageerror', (error) => problems.push(`${kind} ${page.url()}: page error ${error.message}`));
}

async function shoot(page, name, path) {
  if (path) await page.goto(`${base}${path}`);
  await page.waitForLoadState('networkidle');
  // Scroll through once, as a reader would, so lazily loaded photos further down are fetched.
  await page.evaluate(async () => {
    for (let y = 0; y < document.documentElement.scrollHeight; y += window.innerHeight / 2) {
      window.scrollTo(0, y);
      await new Promise((resolve) => setTimeout(resolve, 60));
    }
    window.scrollTo(0, 0);
  });
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(500);
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  if (overflow > 0) problems.push(`${name}: horizontal overflow of ${overflow}px`);
  await page.screenshot({ path: new URL(`${name}.png`, out).pathname.replace(/^\/([A-Z]:)/, '$1'), fullPage: true });
}

const KINDS = [
  ['desktop', { viewport: { width: 1280, height: 800 } }],
  ['tablet', devices['iPad (gen 7)']],
  ['phone', devices['iPhone 13']],
];

const browser = await chromium.launch();
for (const [kind, options] of KINDS) {
  const pub = await (await browser.newContext({ ...ctxOptions, ...options })).newPage();
  watch(pub, kind);
  await pub.goto(base);
  await useLanguage(pub);
  for (const [name, path] of [['landing', '/'], ['login', '/login'], ['signup', '/signup'], ['forgot', '/forgot-password']]) await shoot(pub, `${kind}-public-${name}`, path);

  const member = await (await browser.newContext({ ...ctxOptions, ...options })).newPage();
  watch(member, kind);
  await login(member, 'e2e-ayla@soulm.test', 'E2e-Member-Pass1');
  for (const [name, path] of [['discover', '/app/discover'], ['likes', '/app/likes'], ['matches', '/app/matches'], ['messages', '/app/conversations'], ['profile', '/app/profile'], ['settings', '/app/settings'], ['edit', '/app/settings/profile'], ['notifications', '/app/notifications']]) await shoot(member, `${kind}-member-${name}`, path);
  await member.goto(`${base}/app/conversations`);
  const firstChat = member.locator('.chat-list__item').first();
  if (await firstChat.waitFor({ timeout: 8000 }).then(() => true, () => false)) {
    await firstChat.click();
    await member.getByRole('log').waitFor();
    await shoot(member, `${kind}-member-chat`);
  }

  if (kind !== 'phone') {
    const staff = await (await browser.newContext({ ...ctxOptions, ...options })).newPage();
    watch(staff, kind);
    await login(staff, 'e2e-moderator@soulm.test', 'E2e-Moderator-Pass1');
    for (const [name, path] of [['overview', '/moderator'], ['photos', '/moderator/pending-images'], ['history', '/moderator/photo-reviews'], ['complaints', '/moderator/complaints'], ['people', '/moderator/users']]) await shoot(staff, `${kind}-moderator-${name}`, path);
  }
  if (kind === 'desktop') {
    const manager = await (await browser.newContext({ ...ctxOptions, ...options })).newPage();
    watch(manager, kind);
    await login(manager, 'e2e-manager@soulm.test', 'E2e-Manager-Pass1');
    for (const [name, path] of [['overview', '/manager'], ['moderators', '/manager/moderators']]) await shoot(manager, `${kind}-manager-${name}`, path);
  }
}
await browser.close();
console.log(problems.length ? `problems:\n${problems.join('\n')}` : 'no overflow and no page errors');
console.log(`screens written to ${out.pathname}`);
