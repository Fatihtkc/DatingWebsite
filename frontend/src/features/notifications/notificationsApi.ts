import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { NotificationItem, NotificationSettings } from '@/types/account';

/** GET /api/notifications, newest first. */
export async function listNotifications(params: PageParams, signal?: AbortSignal): Promise<Page<NotificationItem>> {
  const { data } = await http.get<Page<NotificationItem>>('/api/notifications', { params, signal });
  return data;
}

/** GET /api/notifications/unread-count: a bare JSON number. */
export async function getUnreadCount(signal?: AbortSignal): Promise<number> {
  const { data } = await http.get<number>('/api/notifications/unread-count', { signal });
  return data;
}

/** PUT /api/notifications/mark-all-read. There is no way to mark a single notification. */
export async function markAllNotificationsRead(signal?: AbortSignal): Promise<void> {
  await http.put('/api/notifications/mark-all-read', null, { signal });
}

/** GET /api/notifications/settings (USER). Without a stored row the server answers its defaults (all on). */
export async function getNotificationSettings(signal?: AbortSignal): Promise<NotificationSettings> {
  const { data } = await http.get<NotificationSettings>('/api/notifications/settings', { signal });
  return data;
}

/**
 * PUT /api/notifications/settings (USER). Sends all three switches: each is required (400 VALIDATION_FAILED
 * otherwise). Creates the row when none exists. Switching a type off stops both the stored notification and
 * the push for it.
 */
export async function updateNotificationSettings(settings: NotificationSettings, signal?: AbortSignal): Promise<void> {
  await http.put('/api/notifications/settings', settings, { signal });
}

/**
 * PUT /api/notifications/fcm-token {token} (USER) → 200. Stores this browser's FCM registration token as the
 * member's ONE push token (it replaces any earlier one). FcmTokenUpdateDTO: `token` must not be blank.
 */
/**
 * DELETE /api/notifications/fcm-token {token} (USER, V12): removes this browser from the member's push devices.
 * 204, also for a token the server does not know. Called on log out and on "turn off", while the session is valid.
 */
export async function removeFcmToken(token: string, signal?: AbortSignal): Promise<void> {
  await http.delete('/api/notifications/fcm-token', { data: { token }, signal });
}

/**
 * PUT /api/notifications/fcm-token {token, proof?} (USER): binds this browser to the member's push devices. V13:
 * a token not yet this member's needs `proof`, the code the server pushed to this browser
 * (`requestDeviceChallenge`); without it: 428 DEVICE_PROOF_REQUIRED (also for a wrong, used or expired code).
 */
export async function updateFcmToken(token: string, proof?: string, signal?: AbortSignal): Promise<void> {
  await http.put('/api/notifications/fcm-token', proof ? { token, proof } : { token }, { signal });
}

/**
 * POST /api/notifications/fcm-token/challenge {token} (USER, V13): the server pushes a one-time code to this token
 * (202); the service worker hands it to the page. 503 PUSH_UNAVAILABLE without push; 429 over 5 per 10 minutes.
 */
export async function requestDeviceChallenge(token: string, signal?: AbortSignal): Promise<void> {
  await http.post('/api/notifications/fcm-token/challenge', { token }, { signal });
}
