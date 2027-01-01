/*
 * SoulM push service worker (Firebase Cloud Messaging over standard Web Push).
 *
 * The page obtains the FCM token with this registration (scope /firebase-cloud-messaging-push-scope, so it
 * controls no page and has no fetch handler). FCM delivers each message as a Web Push whose data is JSON:
 * { notification: { title, body }, data: { relatedEntityId }, fcmMessageId, ... } (the backend's
 * PushNotificationServiceImpl sets the notification part). No Firebase SDK and no config are needed here.
 *
 * - Foreground: a SoulM tab has focus -> the message is handed to that tab (it shows an in-app notice and
 *   refreshes its notifications), and no system notification is shown.
 * - Background: a system notification; clicking it focuses an open SoulM tab or opens the notifications page.
 */

const NOTIFICATIONS_PATH = '/app/notifications';

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()));

function readPayload(event) {
  if (!event.data) return {};
  try {
    return event.data.json();
  } catch {
    return {};
  }
}

/** The data of an FCM data message (V13 device challenge): { data: { type, code } }. */
function challengeCode(payload){
  const data = payload && payload.data;
  return data && data.type === 'DEVICE_CHALLENGE' && typeof data.code === 'string' ? data.code : null;
}

self.addEventListener('push', (event) => {
  const payload = readPayload(event);
  const code = challengeCode(payload);
  if (code !== null) {
    // V13: the one-time code that proves this browser holds the token. Handed to every SoulM tab (the one that asked
    // is waiting for it); never shown. Browsers require a notification for a push no visible tab handles.
    event.waitUntil(
      (async () => {
        const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
        for (const client of windows) client.postMessage({ type: 'soulm:device-challenge', code });
        if (!windows.some((client) => client.visibilityState === 'visible')) {
          await self.registration.showNotification('SoulM', { body: 'Confirming notifications on this device.', icon: '/favicon.svg', tag: 'soulm-device-challenge' });
        }
      })(),
    );
    return;
  }
  const notification = payload.notification || {};
  const title = typeof notification.title === 'string' && notification.title ? notification.title : 'SoulM';
  const body = typeof notification.body === 'string' ? notification.body : '';

  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      const focused = windows.find((client) => client.focused);
      if (focused) {
        focused.postMessage({ type: 'soulm:push', title, body });
        return;
      }
      await self.registration.showNotification(title, {
        body,
        icon: '/favicon.svg',
        badge: '/favicon.svg',
        tag: typeof payload.fcmMessageId === 'string' ? payload.fcmMessageId : undefined,
        data: { path: NOTIFICATIONS_PATH },
      });
    })(),
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const path = (event.notification.data && event.notification.data.path) || NOTIFICATIONS_PATH;
  const target = new URL(path, self.location.origin).href;

  event.waitUntil(
    (async () => {
      const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      const open = windows.find((client) => new URL(client.url).origin === self.location.origin);
      if (open) {
        await open.focus();
        // This worker controls no page, so client.navigate() is not allowed: the tab routes itself.
        open.postMessage({ type: 'soulm:open', path });
        return;
      }
      await self.clients.openWindow(target);
    })(),
  );
});
