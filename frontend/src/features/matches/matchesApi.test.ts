import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { isMatchedWith } from './matchesApi';

describe('isMatchedWith', () => {
  afterEach(() => vi.restoreAllMocks());

  it('reads the bare boolean from GET /api/matches/with/{userId}', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValueOnce({ data: true }).mockResolvedValueOnce({ data: false });

    await expect(isMatchedWith(8)).resolves.toBe(true);
    await expect(isMatchedWith(8)).resolves.toBe(false);
    expect(get).toHaveBeenCalledWith('/api/matches/with/8', { signal: undefined });
  });

  it('treats anything but true as not matched (read-only)', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: 'yes' });

    await expect(isMatchedWith(8)).resolves.toBe(false);
  });
});
