import { http } from '@/api/axiosInstance';
import { parseAuthResponse } from '@/features/auth/authApi';
import type { AuthResult } from '@/features/auth/types';
import type { UserProfile, UserUpdateRequest } from '@/types/user';

/**
 * PUT /api/users/me/password {oldPassword, newPassword} (USER, 5 per 15 min). A wrong current password is
 * 400 INVALID_PASSWORD. On success every other session of the account ends and the response is a new
 * JwtResponseDTO for this device (same shape as login), which the caller must sign in with.
 */
export async function changeMyPassword(change: { oldPassword: string; newPassword: string }, signal?: AbortSignal): Promise<AuthResult> {
  const { data } = await http.put<unknown>('/api/users/me/password', change, { signal });
  return parseAuthResponse(data);
}

/** PUT /api/users/profile/{id}. Only the owner (role USER) may call it. Overwrites every field: see UserUpdateRequest. */
export async function updateMyProfile(id: number, request: UserUpdateRequest, signal?: AbortSignal): Promise<UserProfile> {
  const { data } = await http.put<UserProfile>(`/api/users/profile/${id}`, request, { signal });
  return data;
}

/**
 * DELETE /api/users/{id} with body {password} (USER, own id only; 5 per 15 min). 204 on success.
 * The account becomes an anonymous tombstone: profile, photos, likes, matches, blocks, notifications and every
 * conversation (both sides) are removed, the e-mail is freed and every session ends. A wrong password is
 * 400 INVALID_PASSWORD; a missing one 400 VALIDATION_FAILED on `password`. Repeating it on an account that is
 * already deleted is a no-op 204 (without a new password check), but the old tokens no longer work then (401).
 */
export async function deleteMyAccount(id: number, password: string, signal?: AbortSignal): Promise<void> {
  await http.delete(`/api/users/${id}`, { data: { password }, signal });
}

/**
 * POST /api/users/me/export `{password}` (USER): a ZIP with data.json and the member's own photos. Wrong password: 400
 * INVALID_PASSWORD. 5 per hour.
 */
export async function exportMyData(password: string, signal?: AbortSignal): Promise<Blob> {
  const { data } = await http.post<ArrayBuffer>('/api/users/me/export', { password }, { signal, responseType: 'arraybuffer', timeout: 120_000 });
  return new Blob([data], { type: 'application/zip' });
}
