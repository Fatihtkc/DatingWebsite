import { t } from '@/i18n';

const TRY_AGAIN = 'You can try again.';

/**
 * Notifications are stored in English (title and body, NotificationService.notify) and translated here. Two are put together
 * from parts; what another member wrote is not in the dictionary and stays as it is.
 */
export function notificationText(text: string): string {
  const match = /^You matched with (.+)!$/.exec(text)?.[1];
  if (match) return t('You matched with {name}!', { name: match });
  if (text.endsWith(` ${TRY_AGAIN}`)) return `${t(text.slice(0, -TRY_AGAIN.length - 1))} ${t(TRY_AGAIN)}`;
  return t(text);
}
