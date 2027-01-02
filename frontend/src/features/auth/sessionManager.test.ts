import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http, publicHttp } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { SESSION_KEY, tokenStore } from '@/api/tokenStore';
import { applyAuthResult, clearSession, getCurrentSession, renewSession } from './sessionManager';

const answer = { id: 7, username: 'ada', token: 'access-2', role: 'USER' };
const session = { userId: 7, role: 'USER' as const, accountName: 'ada' };

describe('session with the refresh token in an HttpOnly cookie', () => {
  beforeEach(() => {
    localStorage.clear();
    clearSession();
  });
  afterEach(() => vi.restoreAllMocks());

  it('sends cookies with every request', () => {
    expect(publicHttp.defaults.withCredentials).toBe(true);
    expect(http.defaults.withCredentials).toBe(true);
  });

  it('stores a marker only, never a token', () => {
    applyAuthResult({ session, accessToken: 'access-1' });
    expect({ ...localStorage }).toEqual({ [SESSION_KEY]: '1' });
    expect(tokenStore.getAccessToken()).toBe('access-1');
  });

  it('asks for no refresh when this browser has no session', async () => {
    const post = vi.spyOn(publicHttp, 'post');
    await expect(renewSession()).resolves.toBeNull();
    expect(post).not.toHaveBeenCalled();
  });

  it('renews once for concurrent callers, without a body', async () => {
    localStorage.setItem(SESSION_KEY, '1');
    const post = vi.spyOn(publicHttp, 'post').mockResolvedValue({ data: answer });
    await expect(Promise.all([renewSession(), renewSession()])).resolves.toEqual(['access-2', 'access-2']);
    expect(post).toHaveBeenCalledOnce();
    expect(post.mock.calls[0]?.slice(0, 2)).toEqual(['/api/auth/refresh', undefined]);
    expect(getCurrentSession()).toEqual(session);
  });

  it('tells a refused session from an outage', async () => {
    localStorage.setItem(SESSION_KEY, '1');
    const post = vi.spyOn(publicHttp, 'post');
    post.mockRejectedValueOnce(new ApiError({ kind: 'http', status: 401, code: 'INVALID_REFRESH_TOKEN', message: 'x' }));
    await expect(renewSession()).resolves.toBeNull();
    post.mockRejectedValueOnce(new ApiError({ kind: 'http', status: 503, message: 'x' }));
    await expect(renewSession()).rejects.toBeInstanceOf(ApiError);
    expect(tokenStore.hasSession()).toBe(true);
  });
});
