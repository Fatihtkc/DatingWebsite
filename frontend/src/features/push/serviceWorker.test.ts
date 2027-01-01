import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { runInNewContext } from 'node:vm';
import { beforeEach, describe, expect, it, vi } from 'vitest';

/** Runs public/firebase-messaging-sw.js in a fake service-worker global and captures its event handlers. */
const SOURCE = readFileSync(resolve(__dirname, '../../../public/firebase-messaging-sw.js'), 'utf-8');

type Handler = (event: Record<string, unknown>) => void;

function loadWorker(windows: Array<{ url: string; focused: boolean; visibilityState?: string }>) {
  const handlers: Record<string, Handler> = {};
  const clients = windows.map((window) => ({ ...window, postMessage: vi.fn(), focus: vi.fn(async () => undefined) }));
  const self = {
    addEventListener: (type: string, handler: Handler) => {
      handlers[type] = handler;
    },
    skipWaiting: vi.fn(),
    location: { origin: 'http://localhost:3000' },
    registration: { showNotification: vi.fn(async () => undefined) },
    clients: { matchAll: vi.fn(async () => clients), openWindow: vi.fn(async () => undefined), claim: vi.fn() },
  };
  runInNewContext(SOURCE, { self, URL });
  return { handlers, self, clients };
}

async function dispatch(handler: Handler, event: Record<string, unknown>) {
  let pending: Promise<unknown> = Promise.resolve();
  handler({ ...event, waitUntil: (promise: Promise<unknown>) => (pending = promise) });
  await pending;
}

const pushEvent = (payload: unknown) => ({ data: { json: () => payload } });
const FCM_PAYLOAD = { notification: { title: 'New Match! 🎉', body: 'You matched with Ayla Demir!' }, data: { relatedEntityId: '12' }, fcmMessageId: 'm-1' };

describe('push service worker', () => {
  beforeEach(() => vi.clearAllMocks());

  it('shows a system notification when no SoulM tab has focus (background)', async () => {
    const { handlers, self } = loadWorker([{ url: 'http://localhost:3000/app/discover', focused: false }]);

    await dispatch(handlers.push!, pushEvent(FCM_PAYLOAD));

    expect(self.registration.showNotification).toHaveBeenCalledWith('New Match! 🎉', expect.objectContaining({ body: 'You matched with Ayla Demir!', tag: 'm-1', data: { path: '/app/notifications' } }));
  });

  it('hands the message to the focused tab instead (foreground)', async () => {
    const { handlers, self, clients } = loadWorker([{ url: 'http://localhost:3000/app/discover', focused: true }]);

    await dispatch(handlers.push!, pushEvent(FCM_PAYLOAD));

    expect(clients[0]!.postMessage).toHaveBeenCalledWith({ type: 'soulm:push', title: 'New Match! 🎉', body: 'You matched with Ayla Demir!' });
    expect(self.registration.showNotification).not.toHaveBeenCalled();
  });

  it('still shows something for an unreadable or empty push', async () => {
    const { handlers, self } = loadWorker([]);

    await dispatch(handlers.push!, { data: { json: () => { throw new Error('not json'); } } });
    await dispatch(handlers.push!, { data: null });

    expect(self.registration.showNotification).toHaveBeenCalledTimes(2);
    expect(self.registration.showNotification).toHaveBeenCalledWith('SoulM', expect.anything());
  });

  it('hands a device code (V13) to every SoulM tab without showing it', async () => {
    const { handlers, self, clients } = loadWorker([
      { url: 'http://localhost:3000/app/settings', focused: true, visibilityState: 'visible' },
      { url: 'http://localhost:3000/app/likes', focused: false, visibilityState: 'hidden' },
    ]);

    await dispatch(handlers.push!, pushEvent({ data: { type: 'DEVICE_CHALLENGE', code: 'c-1' } }));

    for (const client of clients) expect(client.postMessage).toHaveBeenCalledWith({ type: 'soulm:device-challenge', code: 'c-1' });
    expect(self.registration.showNotification).not.toHaveBeenCalled();
  });

  it('shows a short notice for a device code when no SoulM tab is visible (browsers require one)', async () => {
    const { handlers, self } = loadWorker([{ url: 'http://localhost:3000/app/likes', focused: false, visibilityState: 'hidden' }]);

    await dispatch(handlers.push!, pushEvent({ data: { type: 'DEVICE_CHALLENGE', code: 'c-2' } }));

    expect(self.registration.showNotification).toHaveBeenCalledWith('SoulM', expect.objectContaining({ body: 'Confirming notifications on this device.' }));
    expect(JSON.stringify((self.registration.showNotification as ReturnType<typeof vi.fn>).mock.calls)).not.toContain('c-2');
  });

  it('a click focuses an open SoulM tab and asks it to route, or opens the notifications page', async () => {
    const open = loadWorker([{ url: 'http://localhost:3000/app/likes', focused: false }]);
    const close = vi.fn();
    await dispatch(open.handlers.notificationclick!, { notification: { close, data: { path: '/app/notifications' } } });
    expect(close).toHaveBeenCalled();
    expect(open.clients[0]!.focus).toHaveBeenCalled();
    expect(open.clients[0]!.postMessage).toHaveBeenCalledWith({ type: 'soulm:open', path: '/app/notifications' });

    const none = loadWorker([]);
    await dispatch(none.handlers.notificationclick!, { notification: { close: vi.fn(), data: {} } });
    expect(none.self.clients.openWindow).toHaveBeenCalledWith('http://localhost:3000/app/notifications');
  });
});
