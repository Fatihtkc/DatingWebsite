import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { changeMyPassword, deleteMyAccount } from './profileApi';

describe('changeMyPassword', () => {
  afterEach(() => vi.restoreAllMocks());

  it('PUTs /api/users/me/password and returns the new session from the login-shaped response', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({
      data: { id: 3, username: 'member', token: 'new-access', refreshToken: 'new-refresh', role: 'USER' },
    });

    const result = await changeMyPassword({ oldPassword: 'OldPassword123', newPassword: 'NewPassword1234' });

    expect(put).toHaveBeenCalledWith('/api/users/me/password', { oldPassword: 'OldPassword123', newPassword: 'NewPassword1234' }, { signal: undefined });
    expect(result.accessToken).toBe('new-access');
    expect(result.refreshToken).toBe('new-refresh');
    expect(result.session.userId).toBe(3);
  });
});

describe('deleteMyAccount', () => {
  afterEach(() => vi.restoreAllMocks());

  it('DELETEs the own account with the current password in a JSON body', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ status: 204, data: '' });

    await deleteMyAccount(7, 'Password12345');

    expect(del).toHaveBeenCalledWith('/api/users/7', { data: { password: 'Password12345' }, signal: undefined });
  });
});
