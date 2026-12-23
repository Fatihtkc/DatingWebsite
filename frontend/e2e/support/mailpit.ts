import { expect } from '@playwright/test';

const MAILPIT = 'http://localhost:8025/api/v1';

interface Summary { ID: string; To: Array<{ Address: string }>; Created: string }

/** Waits for the newest e-mail to `address` that arrived after `since`, and returns its plain text. */
export async function latestMailText(address: string, since: Date): Promise<string> {
  let text = '';
  await expect
    .poll(
      async () => {
        const response = await fetch(`${MAILPIT}/search?query=${encodeURIComponent(`to:${address}`)}`);
        const { messages } = (await response.json()) as { messages: Summary[] };
        const fresh = messages.filter((message) => new Date(message.Created) >= since);
        if (fresh.length === 0) return false;
        const detail = await fetch(`${MAILPIT}/message/${fresh[0]!.ID}`);
        text = ((await detail.json()) as { Text: string }).Text;
        return true;
      },
      { timeout: 20_000, message: `no e-mail to ${address}` },
    )
    .toBe(true);
  return text;
}

export async function verificationCode(address: string, since: Date): Promise<string> {
  const code = /\b(\d{6})\b/.exec(await latestMailText(address, since))?.[1];
  if (!code) throw new Error('No 6-digit code in the e-mail.');
  return code;
}

export async function resetLink(address: string, since: Date): Promise<string> {
  // S9: the token is in the fragment (#token=); older mails had ?token=.
  const link = /(https?:\/\/\S+\/reset-password[#?]token=\S+)/.exec(await latestMailText(address, since))?.[1];
  if (!link) throw new Error('No reset link in the e-mail.');
  return link;
}
