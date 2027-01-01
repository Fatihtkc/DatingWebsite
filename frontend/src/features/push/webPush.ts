import type { Messaging } from 'firebase/messaging';
import { env } from '@/config/env';
import { ApiError } from '@/api/errors';
import { removeFcmToken, requestDeviceChallenge, updateFcmToken } from '@/features/notifications/notificationsApi';
import { loadFirebaseSdk } from './firebaseSdk';

/**
 * Browser (FCM Web Push) registration for the signed-in member.
 *
 * Backend contract (NotificationController, NotificationServiceImpl, PushNotificationServiceImpl):
 *  - PUT /api/notifications/fcm-token {token} (USER) registers this browser as one of the member's devices (V12;
 *    up to 10, every one gets the pushes). A token registered to another member moves to this one (shared browser).
 *  - DELETE /api/notifications/fcm-token {token} removes it again (log out, "turn off"). Without a session (it
 *    expired or was refused) only deleteToken() runs here: FCM then reports the token as UNREGISTERED and the
 *    backend forgets it on the next send.
 *  - Pushes are sent for new matches, likes and messages (messages only while the member has no open chat
 *    connection), subject to the member's notification settings.
 *
 * The Firebase SDK is loaded only when push is used, never on page load.
 */

/** The service worker that receives the pushes (public/firebase-messaging-sw.js). Its own scope: it controls no page. */
export const PUSH_SW_URL = '/firebase-messaging-sw.js';
export const PUSH_SW_SCOPE = '/firebase-cloud-messaging-push-scope';
/** Which member's token this browser holds (a user id), so a different member signing in here never gets them. */
export const PUSH_OWNER_KEY = 'soulm.push.owner';

export type PushAvailability = 'unconfigured' | 'unsupported' | 'available';

let messagingPromise: Promise<Messaging> | null = null;

async function loadMessaging(): Promise<Messaging> {
  const config = env.firebase;
  if (!config) throw new Error('Push notifications are not configured.');
  messagingPromise ??= (async () => {
    const { app: { getApp, getApps, initializeApp }, messaging: { getMessaging } } = await loadFirebaseSdk();
    const appConfig = { apiKey: config.apiKey, authDomain: config.authDomain, projectId: config.projectId, storageBucket: config.storageBucket, messagingSenderId: config.messagingSenderId, appId: config.appId };
    const app = getApps().length > 0 ? getApp() : initializeApp(appConfig);
    return getMessaging(app);
  })();
  return messagingPromise;
}

/** Whether push can work here: configured, a secure context, and a browser with service workers, Push API and FCM support. */
export async function detectPushAvailability(): Promise<PushAvailability> {
  if (!env.firebase) return 'unconfigured';
  if (typeof window === 'undefined' || !window.isSecureContext) return 'unsupported';
  if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window)) return 'unsupported';
  try {
    const { messaging: { isSupported } } = await loadFirebaseSdk();
    return (await isSupported()) ? 'available' : 'unsupported';
  } catch {
    return 'unsupported';
  }
}

export function notificationPermission(): NotificationPermission {
  return typeof Notification === 'undefined' ? 'denied' : Notification.permission;
}

export function pushOwner(): string | null {
  return localStorage.getItem(PUSH_OWNER_KEY);
}

async function activeRegistration(): Promise<ServiceWorkerRegistration> {
  const registration = await navigator.serviceWorker.register(PUSH_SW_URL, { scope: PUSH_SW_SCOPE });
  const worker = registration.installing ?? registration.waiting;
  if (!registration.active && worker) {
    await new Promise<void>((resolve) => {
      worker.addEventListener('statechange', () => {
        if (worker.state === 'activated') resolve();
      });
    });
  }
  return registration;
}

async function currentToken(): Promise<string> {
  const config = env.firebase;
  if (!config) throw new Error('Push notifications are not configured.');
  const [registration, messaging, { messaging: { getToken } }] = await Promise.all([activeRegistration(), loadMessaging(), loadFirebaseSdk()]);
  return getToken(messaging, { vapidKey: config.vapidKey, serviceWorkerRegistration: registration });
}

/** How long to wait for the code the server pushes to this browser (V13). */
export const CHALLENGE_TIMEOUT_MS = 20_000;

/** The next device code the service worker hands to this page (public/firebase-messaging-sw.js). */
function nextDeviceCode(timeoutMs: number): { code: Promise<string>; cancel: () => void } {
  let cancel = () => {};
  const code = new Promise<string>((resolve, reject) => {
    const onMessage = (event: MessageEvent) => {
      const data = event.data as { type?: unknown; code?: unknown } | null;
      if (data?.type === 'soulm:device-challenge' && typeof data.code === 'string') {
        cancel();
        resolve(data.code);
      }
    };
    const timer = setTimeout(() => {
      cancel();
      reject(new Error('No device code arrived.'));
    }, timeoutMs);
    cancel = () => {
      clearTimeout(timer);
      navigator.serviceWorker.removeEventListener('message', onMessage);
    };
    navigator.serviceWorker.addEventListener('message', onMessage);
  });
  return { code, cancel };
}

function proofRequired(error: unknown): boolean {
  return error instanceof ApiError && error.status === 428;
}

/**
 * V13: binds the token to the member. A token that is already the member's goes straight through; any other needs
 * proof that this browser holds it: the server pushes a one-time code to the token, the service worker hands it
 * to this page, and it is sent back. Knowing a token alone is not enough, so nobody can take over another
 * member's device.
 */
export async function registerToken(token: string, timeoutMs = CHALLENGE_TIMEOUT_MS): Promise<void> {
  try {
    await updateFcmToken(token);
    return;
  } catch (error) {
    if (!proofRequired(error)) throw error;
  }
  const waiting = nextDeviceCode(timeoutMs); // listen first: the push can arrive before the request returns
  try {
    await requestDeviceChallenge(token);
    const code = await waiting.code;
    try {
      await updateFcmToken(token, code);
    } catch (error) {
      if (!proofRequired(error)) throw error;
      // The push can arrive a moment before the server's commit: one retry after a short wait.
      await new Promise((resolve) => setTimeout(resolve, 1000));
      await updateFcmToken(token, code);
    }
  } finally {
    waiting.cancel();
  }
}

/**
 * Asks for permission (call it from a click: browsers ignore or penalise prompts without a user gesture),
 * then registers this browser for the member. Resolves to the resulting permission.
 */
export async function enablePush(userId: number): Promise<NotificationPermission> {
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') return permission;
  const token = await currentToken();
  await registerToken(token);
  localStorage.setItem(PUSH_OWNER_KEY, String(userId));
  return permission;
}

/**
 * Stops pushes to this browser. With `unregister` (the member is still signed in: log out, "turn off") the server
 * removes this device first; then the browser deletes its FCM token. Without it (the session is already gone) only
 * the token is deleted, and the server forgets it when FCM refuses the next push.
 */
export async function disablePush({ unregister = false }: { unregister?: boolean } = {}): Promise<void> {
  localStorage.removeItem(PUSH_OWNER_KEY);
  if (!env.firebase) return;
  try {
    const [messaging, { messaging: { deleteToken, getToken } }] = await Promise.all([loadMessaging(), loadFirebaseSdk()]);
    if (unregister && notificationPermission() === 'granted') {
      try {
        const registration = await navigator.serviceWorker.getRegistration(PUSH_SW_SCOPE);
        if (registration) {
          const token = await getToken(messaging, { vapidKey: env.firebase.vapidKey, serviceWorkerRegistration: registration });
          if (token) await removeFcmToken(token);
        }
      } catch {
        // The server could not be told: deleting the token below still stops the pushes.
      }
    }
    await deleteToken(messaging);
  } catch {
    // Nothing registered, or offline: the token then simply stays unused.
  }
}

/**
 * Runs once per signed-in session (UserLayout). If this browser was turned on by THIS member and permission is
 * still granted, the token is sent again: FCM may rotate it, and "most recently used browser wins" matches the
 * backend's one-token model. If it was turned on by ANOTHER member (a shared browser whose previous session simply
 * expired), that registration is removed first, so nobody receives someone else's notifications.
 */
export async function syncPush(userId: number): Promise<void> {
  const owner = pushOwner();
  if (owner === null) return;
  if (owner !== String(userId)) {
    await disablePush(); // the other member's session is gone: only the token can be deleted
    return;
  }
  if (notificationPermission() !== 'granted' || (await detectPushAvailability()) !== 'available') {
    localStorage.removeItem(PUSH_OWNER_KEY); // permission was revoked in the browser settings
    return;
  }
  await registerToken(await currentToken());
}

/** Best effort and bounded: signing out must never wait on the push service. */
export async function disablePushOnSignOut(timeoutMs = 3000): Promise<void> {
  if (pushOwner() === null) return;
  await Promise.race([disablePush({ unregister: true }), new Promise((resolve) => setTimeout(resolve, timeoutMs))]);
}
