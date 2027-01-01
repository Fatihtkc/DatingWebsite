import { afterEach, describe, expect, it, vi } from 'vitest';
import { publicHttp } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { checkUser, parseAuthResponse } from './authApi';

describe('parseAuthResponse (JwtResponseDTO)', () => {
  it('maps the backend field names, including `token` for the access token', () => {
    expect(parseAuthResponse({ id: 7, username: 'ada', token: 'a.b.c', refreshToken: 'r', role: 'USER' })).toEqual({
      session: { userId: 7, role: 'USER', accountName: 'ada' },
      accessToken: 'a.b.c',
      refreshToken: 'r',
    });
  });

  it('rejects unknown roles and missing tokens instead of guessing', () => {
    expect(() => parseAuthResponse({ id: 1, username: 'x', token: 't', refreshToken: 'r', role: 'ADMIN' })).toThrow(ApiError);
    expect(() => parseAuthResponse({ id: 1, username: 'x', accessToken: 't', refreshToken: 'r', role: 'USER' })).toThrow(ApiError);
    expect(() => parseAuthResponse(null)).toThrow(ApiError);
  });
});

describe('checkUser (S9)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('sends the address and the username in a JSON body, never in the URL', async () => {
    const post = vi.spyOn(publicHttp, 'post').mockResolvedValue({ data: undefined });
    const get = vi.spyOn(publicHttp, 'get');

    await checkUser('ann@example.test', 'ann_1');

    expect(post).toHaveBeenCalledWith('/api/users/check-user', { email: 'ann@example.test', username: 'ann_1' }, expect.anything());
    const [url, , config] = post.mock.calls[0] ?? [];
    expect(String(url)).not.toContain('ann@example.test');
    expect(config).not.toHaveProperty('params');
    expect(get).not.toHaveBeenCalled();
  });
});
