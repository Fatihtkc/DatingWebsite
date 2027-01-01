import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/api/errors';

const api = vi.hoisted(() => ({
  updateFcmToken: vi.fn<(token: string, proof?: string) => Promise<void>>(async () => undefined),
  requestDeviceChallenge: vi.fn<(token: string) => Promise<void>>(async () => undefined),
  removeFcmToken: vi.fn(async () => undefined),
}));
vi.mock('@/features/notifications/notificationsApi', () => api);
vi.mock('./firebaseSdk', () => ({ loadFirebaseSdk: async () => ({ app: {}, messaging: {} }) }));
vi.mock('@/config/env', () => ({ env: { apiBaseUrl: 'http://localhost:8080', firebase: null } }));

import { registerToken } from './webPush';

const proofRequired = () => new ApiError({ kind: 'http', status: 428, code: 'DEVICE_PROOF_REQUIRED', message: 'Confirm this device.' });

/** navigator.serviceWorker as an event target, so the test can play the service worker's message. */
const worker = new EventTarget();
function postFromWorker(data: unknown) {
  worker.dispatchEvent(new MessageEvent('message', { data }));
}

describe('registerToken (V13: proof that this browser holds the token)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    Object.defineProperty(navigator, 'serviceWorker', { value: worker, configurable: true });
  });

  it('binds a token that is already this member’s without any proof', async () => {
    await registerToken('tok');

    expect(api.updateFcmToken).toHaveBeenCalledWith('tok');
    expect(api.requestDeviceChallenge).not.toHaveBeenCalled();
  });

  it('asks for a code, takes it from the service worker and sends it back', async () => {
    api.updateFcmToken.mockRejectedValueOnce(proofRequired());
    api.requestDeviceChallenge.mockImplementationOnce(async () => {
      // Other tabs' or unrelated messages are ignored; the code arrives by push.
      postFromWorker({ type: 'soulm:push', title: 'x' });
      setTimeout(() => postFromWorker({ type: 'soulm:device-challenge', code: 'code-123' }), 10);
    });

    await registerToken('tok', 2000);

    expect(api.requestDeviceChallenge).toHaveBeenCalledWith('tok');
    expect(api.updateFcmToken).toHaveBeenLastCalledWith('tok', 'code-123');
  });

  it('retries once when the code beat the server’s commit', async () => {
    api.updateFcmToken.mockRejectedValueOnce(proofRequired()).mockRejectedValueOnce(proofRequired());
    api.requestDeviceChallenge.mockImplementationOnce(async () => {
      postFromWorker({ type: 'soulm:device-challenge', code: 'code-9' });
    });

    await registerToken('tok', 2000);

    expect(api.updateFcmToken).toHaveBeenCalledTimes(3);
    expect(api.updateFcmToken).toHaveBeenLastCalledWith('tok', 'code-9');
  });

  it('gives up when no code arrives (this browser does not hold the token)', async () => {
    api.updateFcmToken.mockRejectedValueOnce(proofRequired());

    await expect(registerToken('someone-elses-token', 50)).rejects.toThrow('No device code arrived.');
    expect(api.updateFcmToken).toHaveBeenCalledTimes(1);
  });

  it('passes other server refusals on unchanged', async () => {
    const unavailable = new ApiError({ kind: 'http', status: 503, code: 'PUSH_UNAVAILABLE', message: 'Notifications are not available right now.' });
    api.updateFcmToken.mockRejectedValueOnce(proofRequired());
    api.requestDeviceChallenge.mockRejectedValueOnce(unavailable);

    await expect(registerToken('tok', 50)).rejects.toBe(unavailable);
  });
});
