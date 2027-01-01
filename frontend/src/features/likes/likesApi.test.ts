import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { listMyLikes, MY_LIKES_PATH } from './likesApi';

describe('listMyLikes', () => {
  afterEach(() => vi.restoreAllMocks());

  it('calls GET /api/likes/mylikes with paging only (root issue F2), never a user id', async () => {
    const empty = { content: [], totalElements: 0, totalPages: 0, number: 0, size: 20, first: true, last: true, numberOfElements: 0, empty: true };
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: empty });

    await expect(listMyLikes({ page: 1, size: 20 })).resolves.toEqual(empty);

    expect(MY_LIKES_PATH).toBe('/api/likes/mylikes');
    expect(get).toHaveBeenCalledWith('/api/likes/mylikes', { params: { page: 1, size: 20 }, signal: undefined });
  });
});
