import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { StaffAccountRequest, StaffProfile, UserAccountFlags, UserAdmin, UserStats } from '@/types/account';
import { Role } from '@/types/enums';
import type { UserProfile } from '@/types/user';

const UPLOAD_TIMEOUT_MS = 120_000;

export interface PasswordChange {
  oldPassword: string;
  newPassword: string;
}

/** The two kinds of staff account a manager administers. Paths differ only in this word. */
export type StaffKind = 'moderator' | 'manager';

/**
 * PUT /api/admin/moderator/change-password (MODERATOR only) or /manager/change-password (MANAGER only),
 * PasswordChangeRequestDTO → 204. Since Phase 5 each endpoint admits only its own role (another role gets
 * 403), and a successful change ends EVERY session of the account, this one included: the caller must sign
 * out. Wrong current password: 400 INVALID_PASSWORD. 5 attempts per 15 minutes.
 */
export async function changeMyStaffPassword(role: typeof Role.MODERATOR | typeof Role.MANAGER, change: PasswordChange, signal?: AbortSignal): Promise<void> {
  const path = role === Role.MODERATOR ? '/api/admin/moderator/change-password' : '/api/admin/manager/change-password';
  await http.put(path, change, { signal });
}

/**
 * GET /api/admin/moderators or /api/admin/managers (MANAGER only), Page<ModeratorUpdateDTO | ManagerUpdateDTO>.
 * Each entry is a StaffProfile (no password, `imageUrl` relative /uploads/… or null).
 */
export async function listStaff(kind: StaffKind, params: PageParams, signal?: AbortSignal): Promise<Page<StaffProfile>> {
  const { data } = await http.get<Page<StaffProfile>>(`/api/admin/${kind}s`, { params, signal });
  return data;
}

/** GET /api/admin/moderator/{id} (MANAGER, MODERATOR) or /api/admin/manager/{id} (MANAGER only). No "me" endpoint. */
export async function getStaff(kind: StaffKind, id: number, signal?: AbortSignal): Promise<StaffProfile> {
  const { data } = await http.get<StaffProfile>(`/api/admin/${kind}/${id}`, { signal });
  return data;
}

/**
 * Turns form values into the JSON part of the multipart request. Names, e-mail and phone are required by the
 * backend (Phase 9: 400 VALIDATION_FAILED otherwise; PUT is a full update, so the dates are written as sent and
 * an empty one clears the stored date). The password goes only into a hire. The image URL is never sent: the
 * backend ignores it and takes the photo from the `image` part.
 */
export function buildStaffPayload(values: StaffAccountRequest, mode: 'create' | 'update'): Record<string, string | null> {
  const payload: Record<string, string | null> = {
    firstName: values.firstName.trim(),
    lastName: values.lastName.trim(),
    email: values.email.trim().toLowerCase(),
    phone: values.phone.replace(/[\s-]/g, ''),
    birthDate: values.birthDate || null,
    startDate: values.startDate || null,
  };
  if (mode === 'create') payload.password = values.password ?? '';
  return payload;
}

function multipartBody(payload: Record<string, string | null>, image: File | null): FormData {
  const body = new FormData();
  body.append('data', new Blob([JSON.stringify(payload)], { type: 'application/json' })); // without the type Spring answers 415
  if (image) body.append('image', image);
  return body;
}

/**
 * POST /api/admin/moderators | /managers (MANAGER only), multipart `data` (…CreateDTO) + optional `image` → 201
 * with the new account. An e-mail used by any account (member or staff, any letter case) or a phone used by the
 * same kind of account is 409 DUPLICATE_RESOURCE. The photo goes through the image checks and moderation (422
 * CONTENT_POLICY_VIOLATION when refused).
 */
export async function hireStaff(kind: StaffKind, values: StaffAccountRequest, image: File | null, signal?: AbortSignal): Promise<StaffProfile> {
  const { data } = await http.post<StaffProfile>(`/api/admin/${kind}s`, multipartBody(buildStaffPayload(values, 'create'), image), {
    signal,
    timeout: UPLOAD_TIMEOUT_MS,
  });
  return data;
}

/**
 * PUT /api/admin/moderators/{id} | /managers/{id} (MANAGER only), multipart `data` (…UpdateDTO) + optional `image`.
 * Full update. Changing the e-mail ends every session of that account (it signs in again with the new address).
 */
export async function updateStaff(kind: StaffKind, id: number, values: StaffAccountRequest, image: File | null, signal?: AbortSignal): Promise<StaffProfile> {
  const { data } = await http.put<StaffProfile>(`/api/admin/${kind}s/${id}`, multipartBody(buildStaffPayload(values, 'update'), image), {
    signal,
    timeout: UPLOAD_TIMEOUT_MS,
  });
  return data;
}

/**
 * DELETE /api/admin/moderators/{id} | /managers/{id} (MANAGER only) → 204. Ends the account's sessions and
 * deletes its photo. A manager cannot fire themselves: 403 ACCESS_DENIED.
 */
export async function fireStaff(kind: StaffKind, id: number, signal?: AbortSignal): Promise<void> {
  await http.delete(`/api/admin/${kind}s/${id}`, { signal });
}

/**
 * PUT /api/admin/users/{id} (MODERATOR, MANAGER) with a UserAdminDTO → the updated UserAdminDTO. Only approved,
 * banned, confirmed and personalityScore are written, ALL FOUR every time, so send the member's current values
 * for the ones not being changed. Banning ends every session of the member. A deleted member is 404.
 */
export async function updateUserAccountFlags(id: number, flags: UserAccountFlags, signal?: AbortSignal): Promise<UserAdmin> {
  const { data } = await http.put<UserAdmin>(`/api/admin/users/${id}`, flags, { signal });
  return data;
}

/** GET /api/users/allprofiles (MODERATOR, MANAGER): every member except deleted ones, full profiles, paged. */
export async function listAllMembers(params: PageParams, signal?: AbortSignal): Promise<Page<UserProfile>> {
  const { data } = await http.get<Page<UserProfile>>('/api/users/allprofiles', { params, signal });
  return data;
}

/** GET /api/stats (MODERATOR and MANAGER since F12): members only, average age in completed years. */
export async function getUserStats(signal?: AbortSignal): Promise<UserStats> {
  const { data } = await http.get<UserStats>('/api/stats', { signal });
  return data;
}
