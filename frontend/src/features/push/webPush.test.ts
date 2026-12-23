import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const firebase = vi.hoisted(() => ({
  initializeApp: vi.fn(() => ({ name: 'app' })),
  getApps: vi.fn(() => [] as unknown[]),
  getApp: vi.fn(),
  getMessaging: vi.fn(() => ({ messaging: true })),
  getToken: vi.fn(async () => 'fcm-token-1'),
  deleteToken: vi.fn(async () => true),
  isSupported: vi.fn(async () => true),
  updateFcmToken: vi.fn(async () => undefined),
  removeFcmToken: vi.fn(async () => undefined),
  config: {
    apiKey: 'k',
    projectId: 'demo',
    messagingSenderId: '1',
    appId: 'app',
    vapidKey: 'vapid',
  } as Record<string, string> | null,
}));

vi.mock('./firebaseSdk', () => ({
  loadFirebaseSdk: async () => ({
    app: { initializeApp: firebase.initializeApp, getApps: firebase.getApps, getApp: firebase.getApp },
    messaging: {
      getMessaging: firebase.getMessaging,
      getToken: firebase.getToken,
      deleteToken: firebase.deleteToken,
      isSupported: firebase.isSupported,
    },
  }),
}));
vi.mock('@/config/env', () => ({
  env: {
    apiBaseUrl: 'http://localhost:8080',
    get firebase() {
      return firebase.config;
    },
  },
}));
vi.mock('@/features/notifications/notificationsApi', () => ({ updateFcmToken: firebase.updateFcmToken, removeFcmToken: firebase.removeFcmToken }));

const registration = { active: { state: 'activated' }, installing: null, waiting: null };
const register = vi.fn(async () => registration);
let permission: NotificationPermission = 'default';
const requestPermission = vi.fn(async () => permission);

async function load() {
  vi.resetModules();
  return import('./webPush');
}

beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  firebase.config = { apiKey: 'k', projectId: 'demo', messagingSenderId: '1', appId: 'app', vapidKey: 'vapid' };
  permission = 'default';
  Object.defineProperty(window, 'isSecureContext', { value: true, configurable: true });
  Object.defineProperty(navigator, 'serviceWorker', { value: { register, getRegistration: vi.fn(async () => registration) }, configurable: true });
  vi.stubGlobal('PushManager', function PushManager() {});
  vi.stubGlobal('Notification', {
    get permission() {
      return permission;
    },
    requestPermission,
  });
});

afterEach(() => vi.unstubAllGlobals());

describe('detectPushAvailability', () => {
  it('is unconfigured without the Firebase values, and never loads the SDK then', async () => {
    firebase.config = null;
    const { detectPushAvailability } = await load();
    expect(await detectPushAvailability()).toBe('unconfigured');
    expect(firebase.isSupported).not.toHaveBeenCalled();
  });

  it('is unsupported outside a secure context or when FCM says so', async () => {
    const { detectPushAvailability } = await load();
    Object.defineProperty(window, 'isSecureContext', { value: false, configurable: true });
    expect(await detectPushAvailability()).toBe('unsupported');
    Object.defineProperty(window, 'isSecureContext', { value: true, configurable: true });
    firebase.isSupported.mockResolvedValueOnce(false);
    expect(await detectPushAvailability()).toBe('unsupported');
  });

  it('is available with everything in place', async () => {
    const { detectPushAvailability } = await load();
    expect(await detectPushAvailability()).toBe('available');
  });
});

describe('enablePush', () => {
  it('registers the worker in its own scope, gets the token with the VAPID key and sends it to the backend', async () => {
    permission = 'granted';
    const { enablePush, PUSH_OWNER_KEY } = await load();

    expect(await enablePush(7)).toBe('granted');

    expect(register).toHaveBeenCalledWith('/firebase-messaging-sw.js', { scope: '/firebase-cloud-messaging-push-scope' });
    expect(firebase.initializeApp).toHaveBeenCalledWith(expect.not.objectContaining({ vapidKey: expect.anything() }));
    expect(firebase.getToken).toHaveBeenCalledWith({ messaging: true }, { vapidKey: 'vapid', serviceWorkerRegistration: registration });
    expect(firebase.updateFcmToken).toHaveBeenCalledWith('fcm-token-1');
    expect(localStorage.getItem(PUSH_OWNER_KEY)).toBe('7');
  });

  it('does nothing more when the member declines', async () => {
    permission = 'denied';
    const { enablePush, PUSH_OWNER_KEY } = await load();

    expect(await enablePush(7)).toBe('denied');

    expect(firebase.getToken).not.toHaveBeenCalled();
    expect(firebase.updateFcmToken).not.toHaveBeenCalled();
    expect(localStorage.getItem(PUSH_OWNER_KEY)).toBeNull();
  });
});

describe('syncPush', () => {
  it('does nothing when push was never turned on in this browser', async () => {
    permission = 'granted';
    const { syncPush } = await load();
    await syncPush(7);
    expect(firebase.getToken).not.toHaveBeenCalled();
    expect(firebase.updateFcmToken).not.toHaveBeenCalled();
  });

  it('sends the current token again for the member who turned it on (token rotation, latest browser wins)', async () => {
    permission = 'granted';
    localStorage.setItem('soulm.push.owner', '7');
    firebase.getToken.mockResolvedValueOnce('fcm-token-rotated');
    const { syncPush } = await load();

    await syncPush(7);

    expect(firebase.updateFcmToken).toHaveBeenCalledWith('fcm-token-rotated');
  });

  it("removes another member's registration from a shared browser instead of reusing it", async () => {
    permission = 'granted';
    localStorage.setItem('soulm.push.owner', '8');
    const { syncPush } = await load();

    await syncPush(7);

    expect(firebase.deleteToken).toHaveBeenCalled();
    expect(firebase.removeFcmToken).not.toHaveBeenCalled();
    expect(firebase.updateFcmToken).not.toHaveBeenCalled();
    expect(localStorage.getItem('soulm.push.owner')).toBeNull();
  });

  it('forgets the registration when permission was revoked in the browser', async () => {
    permission = 'denied';
    localStorage.setItem('soulm.push.owner', '7');
    const { syncPush } = await load();

    await syncPush(7);

    expect(firebase.updateFcmToken).not.toHaveBeenCalled();
    expect(localStorage.getItem('soulm.push.owner')).toBeNull();
  });
});

describe('signing out', () => {
  it('removes this device on the server, then deletes the token, so this browser stops receiving pushes', async () => {
    permission = 'granted';
    localStorage.setItem('soulm.push.owner', '7');
    const { disablePushOnSignOut } = await load();

    await disablePushOnSignOut();

    expect(firebase.removeFcmToken).toHaveBeenCalledWith('fcm-token-1');
    expect(firebase.removeFcmToken.mock.invocationCallOrder[0]).toBeLessThan(firebase.deleteToken.mock.invocationCallOrder[0] ?? Infinity);
    expect(firebase.deleteToken).toHaveBeenCalled();
    expect(localStorage.getItem('soulm.push.owner')).toBeNull();
  });

  it('still deletes the token when the server cannot be told', async () => {
    permission = 'granted';
    localStorage.setItem('soulm.push.owner', '7');
    firebase.removeFcmToken.mockRejectedValueOnce(new Error('offline'));
    const { disablePushOnSignOut } = await load();

    await disablePushOnSignOut();

    expect(firebase.deleteToken).toHaveBeenCalled();
    expect(localStorage.getItem('soulm.push.owner')).toBeNull();
  });

  it('never holds up the sign-out when the push service hangs', async () => {
    localStorage.setItem('soulm.push.owner', '7');
    firebase.deleteToken.mockImplementationOnce(() => new Promise(() => {}));
    const { disablePushOnSignOut } = await load();

    await expect(disablePushOnSignOut(50)).resolves.toBeUndefined();
  });

  it('skips the SDK entirely when push was never on', async () => {
    const { disablePushOnSignOut } = await load();
    await disablePushOnSignOut();
    expect(firebase.deleteToken).not.toHaveBeenCalled();
  });
});
