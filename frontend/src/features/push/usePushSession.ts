import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { syncPush } from './webPush';

export interface ForegroundPush {
  id: number;
  title: string;
  body: string;
}

/** Messages the push service worker posts to an open SoulM tab (public/firebase-messaging-sw.js). */
export function readWorkerMessage(data: unknown): { type: 'push'; title: string; body: string } | { type: 'open'; path: string } | null {
  if (typeof data !== 'object' || data === null) return null;
  const message = data as Record<string, unknown>;
  if (message.type === 'soulm:push' && typeof message.title === 'string') {
    return { type: 'push', title: message.title, body: typeof message.body === 'string' ? message.body : '' };
  }
  if (message.type === 'soulm:open' && typeof message.path === 'string' && message.path.startsWith('/app/')) {
    return { type: 'open', path: message.path };
  }
  return null;
}

/**
 * For the signed-in member area: keeps this browser's registration current (once per session), shows pushes that
 * arrive while SoulM is in front as an in-app notice (with the notification list refreshed), and follows a click
 * on a system notification to the right page. Does nothing where push is unavailable.
 */
export function usePushSession(userId: number | null) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [notice, setNotice] = useState<ForegroundPush | null>(null);

  useEffect(() => {
    if (userId === null) return;
    void syncPush(userId).catch(() => {
      // Push is optional: a failure here (offline, blocked) must not disturb the app.
    });
  }, [userId]);

  useEffect(() => {
    if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return;
    const onMessage = (event: MessageEvent) => {
      const message = readWorkerMessage(event.data);
      if (!message) return;
      if (message.type === 'open') {
        navigate(message.path);
        return;
      }
      void queryClient.invalidateQueries({ queryKey: ['notifications'] });
      setNotice({ id: Date.now(), title: message.title, body: message.body });
    };
    navigator.serviceWorker.addEventListener('message', onMessage);
    return () => navigator.serviceWorker.removeEventListener('message', onMessage);
  }, [navigate, queryClient]);

  useEffect(() => {
    if (!notice) return;
    const id = window.setTimeout(() => setNotice(null), 8000);
    return () => window.clearTimeout(id);
  }, [notice]);

  return { notice, dismiss: () => setNotice(null) };
}
