import { useCallback, useEffect, useState } from 'react';
import { ApiError, toUserMessage } from '@/api/errors';
import { useAuth } from '@/features/auth/useAuth';
import { t } from '@/i18n';
import { detectPushAvailability, disablePush, enablePush, notificationPermission, pushOwner } from './webPush';

/**
 * - checking: still finding out
 * - unconfigured: the VITE_FIREBASE_* values are missing (a deployment matter, not the member's)
 * - unsupported: this browser or context cannot receive web push (no service workers / Push API, not HTTPS, ...)
 * - denied: the member blocked notifications for this site in the browser
 * - off: possible, not turned on here (or turned on by another member of this browser)
 * - on: this browser receives this member's notifications
 */
export type PushStatus = 'checking' | 'unconfigured' | 'unsupported' | 'denied' | 'off' | 'on';

export function derivePushStatus(availability: 'unconfigured' | 'unsupported' | 'available', permission: NotificationPermission, owner: string | null, userId: number | null): PushStatus {
  if (availability !== 'available') return availability;
  if (permission === 'denied') return 'denied';
  if (permission === 'granted' && userId !== null && owner === String(userId)) return 'on';
  return 'off';
}

export function usePushNotifications() {
  const { state } = useAuth();
  const userId = state.status === 'authenticated' ? state.session.userId : null;
  const [status, setStatus] = useState<PushStatus>('checking');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    setStatus(derivePushStatus(await detectPushAvailability(), notificationPermission(), pushOwner(), userId));
  }, [userId]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const enable = useCallback(async () => {
    if (userId === null) return;
    setBusy(true);
    setError(null);
    try {
      await enablePush(userId);
    } catch (cause) {
      // A refusal from SoulM's server (PUT /api/notifications/fcm-token: 400, 409, 429, ...) keeps its message;
      // a browser or push service failure (no subscription, FCM unreachable) gets the general one.
      const fallback = t("We couldn't turn on notifications for this browser. Please try again later.");
      setError(cause instanceof ApiError ? toUserMessage(cause, fallback) : fallback);
    } finally {
      setBusy(false);
      await refresh();
    }
  }, [userId, refresh]);

  const disable = useCallback(async () => {
    setBusy(true);
    setError(null);
    try {
      await disablePush({ unregister: true });
    } finally {
      setBusy(false);
      await refresh();
    }
  }, [refresh]);

  return { status, busy, error, enable, disable };
}
