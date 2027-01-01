import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { getNotificationSettings, updateNotificationSettings } from './notificationsApi';

describe('notification settings', () => {
  afterEach(() => vi.restoreAllMocks());

  it('reads GET /api/notifications/settings', async () => {
    const stored = { matchNotificationsEnabled: true, messageNotificationsEnabled: false, likeNotificationsEnabled: true };
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: stored });

    await expect(getNotificationSettings()).resolves.toEqual(stored);
    expect(get).toHaveBeenCalledWith('/api/notifications/settings', { signal: undefined });
  });

  it('always sends all three switches, because the server requires each one', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ status: 200, data: '' });
    const next = { matchNotificationsEnabled: false, messageNotificationsEnabled: true, likeNotificationsEnabled: false };

    await updateNotificationSettings(next);

    expect(put).toHaveBeenCalledWith('/api/notifications/settings', next, { signal: undefined });
    expect(Object.keys(put.mock.calls[0]?.[1] as object)).toHaveLength(3);
  });
});
