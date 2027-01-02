import { createHmac } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';

/**
 * The authenticator app of the test accounts. Staff set up two-step verification at their first login on a fresh stack;
 * their keys are kept in e2e/.run/totp.json for the later logins (Playwright loads each test file afresh).
 */
const FILE = new URL('../.run/totp.json', import.meta.url);

function read() {
  try {
    return JSON.parse(readFileSync(FILE, 'utf-8'));
  } catch {
    return {};
  }
}

function write(all) {
  mkdirSync(new URL('.', FILE), { recursive: true });
  writeFileSync(FILE, JSON.stringify(all));
}

function code(secret, step) {
  let bits = '';
  for (const c of secret) bits += 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'.indexOf(c).toString(2).padStart(5, '0');
  const key = Buffer.from(bits.match(/.{8}/g).map((byte) => parseInt(byte, 2)));
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(step));
  const hash = createHmac('sha1', key).update(counter).digest();
  const offset = hash[19] & 15;
  return String((hash.readUInt32BE(offset) & 0x7fffffff) % 1_000_000).padStart(6, '0');
}

/** A code the server has not seen: it takes each time step once, and the next step is valid a little early. */
async function nextCode(email) {
  const all = read();
  const entry = all[email];
  const now = () => Math.floor(Date.now() / 30_000);
  const step = Math.max(now(), entry.lastStep + 1);
  while (step > now() + 1) await new Promise((resolve) => setTimeout(resolve, 500));
  entry.lastStep = step;
  write(all);
  return code(entry.secret, step);
}

/** Completes the login steps after the password, if this account has any. `page` is a Playwright page on /login. */
export async function completeLoginSteps(page, email) {
  const codeField = page.getByLabel('Code from your app');
  await codeField.or(page.locator('body:not(:has(.auth-card))')).first().waitFor();
  if (!(await codeField.isVisible())) return;
  const key = page.locator('.two-factor-key__text');
  const settingUp = await key.isVisible();
  if (settingUp) {
    write({ ...read(), [email]: { secret: (await key.innerText()).replace(/\s/g, ''), lastStep: 0 } });
  }
  await codeField.fill(await nextCode(email));
  await page.getByRole('button', { name: 'Continue' }).click();
  if (settingUp) await page.getByRole('button', { name: 'I saved them' }).click();
}
