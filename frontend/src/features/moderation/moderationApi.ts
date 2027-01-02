import { z } from 'zod';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import type { BanReason, ComplaintResolution, PhotoRejectionReason, MemberStatus, Role } from '@/types/enums';
import { PHOTO_REASONS } from './reasons';
import type { Page, PageParams } from '@/types/api';
import type { Complaint, ComplaintCategory, ComplaintStatus, MemberReview, PendingImage, PhotoReview, StaffProfile, UserAdmin } from '@/types/account';

/** GET /api/moderation/pending-users (MODERATOR). Everyone with approved=false, including banned people. */
export async function listPendingUsers(params: PageParams, signal?: AbortSignal): Promise<Page<UserAdmin>> {
  const { data } = await http.get<Page<UserAdmin>>('/api/moderation/pending-users', { params, signal });
  return data;
}

/** PUT /api/moderation/approve-user/{id} (MODERATOR, MANAGER). Sets approved=true AND banned=false, so it also lifts a ban. */
export async function approveUser(userId: number, signal?: AbortSignal): Promise<UserAdmin> {
  const { data } = await http.put<UserAdmin>(`/api/moderation/approve-user/${userId}`, null, { signal });
  return data;
}

/**
 * PUT /api/moderation/ban-user/{id} {reason} (MODERATOR, MANAGER). Ends the person's sessions. The reason is recorded
 * and shown to them when they try to log in. Someone already banned keeps the first reason.
 */
export async function banUser(userId: number, reason: BanReason, signal?: AbortSignal): Promise<UserAdmin> {
  const { data } = await http.put<UserAdmin>(`/api/moderation/ban-user/${userId}`, { reason }, { signal });
  return data;
}

/** GET /api/moderation/users/{id} (MODERATOR, MANAGER): the account state and its decisions. */
export async function getMemberReview(userId: number, signal?: AbortSignal): Promise<MemberReview> {
  const { data } = await http.get<MemberReview>(`/api/moderation/users/${userId}`, { signal });
  return data;
}

/** GET /api/admin/users/search?name=&status= (MODERATOR, MANAGER). An empty name matches everyone; no status means any. */
export async function searchUsers(name: string, status: MemberStatus | null, params: PageParams, signal?: AbortSignal): Promise<Page<UserAdmin>> {
  const { data } = await http.get<Page<UserAdmin>>('/api/admin/users/search', { params: { name, ...(status && { status }), ...params }, signal });
  return data;
}

/** BanAppealDTO. `bannedBy` and `bannedAt` are null for bans from before decisions were recorded. */
export interface BanAppeal {
  id: number;
  message: string;
  createdAt: string;
  user: { id: number; username: string | null; firstName: string | null };
  reason: BanReason | null;
  bannedAt: string | null;
  bannedBy: { type: Role; id: number; name: string | null } | null;
}

/** GET /api/moderation/appeals (MODERATOR, MANAGER): the open ones, oldest first. */
export async function listAppeals(params: PageParams, signal?: AbortSignal): Promise<Page<BanAppeal>> {
  const { data } = await http.get<Page<BanAppeal>>('/api/moderation/appeals', { params, signal });
  return data;
}

/**
 * PUT /api/moderation/appeals/{id}/accept (lifts the ban) or /reject (keeps it), 204; the member gets an e-mail. 409 when
 * somebody was faster, or OWN_DECISION when the moderator who made the ban rejects.
 */
export async function decideAppeal(id: number, decision: 'accept' | 'reject'): Promise<void> {
  await http.put(`/api/moderation/appeals/${id}/${decision}`);
}

/**
 * GET /api/complaints?status=&category= (MODERATOR, MANAGER), newest first; without status or category: all (F11).
 * category (V14): PROFILE (member reports) or CHAT_PHOTO (reported chat photos).
 */
export async function listComplaints(
  params: PageParams & { status?: ComplaintStatus; category?: ComplaintCategory },
  signal?: AbortSignal,
): Promise<Page<Complaint>> {
  const { data } = await http.get<Page<Complaint>>('/api/complaints', { params, signal });
  return data;
}

/**
 * PUT /api/complaints/{id}/resolve {resolution} (MODERATOR only): 200 with the complaint. Resolving one that is
 * already resolved changes nothing (the first resolution stays). The evidence is kept.
 */
export async function resolveComplaint(id: number, resolution: ComplaintResolution, signal?: AbortSignal): Promise<Complaint> {
  const { data } = await http.put<Complaint>(`/api/complaints/${id}/resolve`, { resolution }, { signal });
  return data;
}

/** GET /api/complaints/{id} */
export async function getComplaint(id: number, signal?: AbortSignal): Promise<Complaint> {
  const { data } = await http.get<Complaint>(`/api/complaints/${id}`, { signal });
  return data;
}

/** DELETE /api/complaints/{id} (MODERATOR). Permanent: the complaint and its evidence files are deleted. Resolving keeps them. */
export async function deleteComplaint(id: number, signal?: AbortSignal): Promise<void> {
  await http.delete(`/api/complaints/${id}`, { signal });
}

const pendingImageSchema = z.object({
  id: z.number(),
  imageUrl: z.string(),
  user: z
    .object({ id: z.number().nullish(), username: z.string().nullish(), firstName: z.string().nullish() })
    .loose()
    .nullish(),
});

/**
 * GET /api/moderation/pending-images (MODERATOR, MANAGER); the doubled "moderation" is in the
 * controller. Since Phase 7 each row is a PendingImageDTO {id, imageUrl, moderationStatus, user {id, username,
 * firstName}}, oldest first; validated defensively anyway. Photos are PENDING when the automatic screening sent
 * them to a person (for example non-explicit nudity or weapons) or could not decide. Staff load the file with
 * their token: pending files are not public.
 */
export async function listPendingImages(params: PageParams, signal?: AbortSignal): Promise<Page<PendingImage>> {
  const { data } = await http.get<Page<unknown>>('/api/moderation/pending-images', { params, signal });
  const parsed = z.array(pendingImageSchema).safeParse(data.content);
  if (!parsed.success) throw new ApiError({ kind: 'unknown', message: 'Unexpected response from the server.', cause: parsed.error });
  return { ...data, content: parsed.data.map((row): PendingImage => ({ id: row.id, imageUrl: row.imageUrl, user: row.user ?? null })) };
}

/**
 * PUT /api/moderation/images/{id}/approve (MODERATOR only since V14; a manager gets 403), 204. Recorded
 * with the moderator and the time. Already approved: nothing changes. A rejected photo: 409 (its file is gone).
 */
export async function approveImage(imageId: number, signal?: AbortSignal): Promise<void> {
  await http.put(`/api/moderation/images/${imageId}/approve`, null, { signal });
}

/**
 * PUT /api/moderation/images/{id}/reject (MODERATOR only since V14), 204, idempotent (Phase 7). The photo
 * is no longer served and its file is deleted after commit; the owner is notified and sees the reason (V17).
 */
export async function rejectImage(imageId: number, reason: PhotoRejectionReason, signal?: AbortSignal): Promise<void> {
  await http.put(`/api/moderation/images/${imageId}/reject`, { reason }, { signal });
}

const photoStatusSchema = z.enum(['PENDING', 'APPROVED', 'REJECTED']);
const photoReviewSchema = z.object({
  id: z.number(),
  imageId: z.number(),
  imageUrl: z.string().nullish(),
  user: z
    .object({ id: z.number().nullish(), username: z.string().nullish(), firstName: z.string().nullish() })
    .loose()
    .nullish(),
  previousStatus: photoStatusSchema,
  decision: photoStatusSchema,
  reason: z.enum(PHOTO_REASONS.map((reason) => reason.value)).nullish(),
  reviewer: z.object({ type: z.enum(['MODERATOR', 'MANAGER']), id: z.number(), name: z.string().nullish() }).loose(),
  reviewedAt: z.string(),
});

/**
 * GET /api/moderation/image-reviews?imageId= (MODERATOR, MANAGER; V14): every moderator decision that
 * changed a photo, newest first; without imageId, all photos. Kept when the owner replaces their photos; removed
 * with the owner's account.
 */
export async function listPhotoReviews(params: PageParams & { imageId?: number }, signal?: AbortSignal): Promise<Page<PhotoReview>> {
  const { data } = await http.get<Page<unknown>>('/api/moderation/image-reviews', { params, signal });
  const parsed = z.array(photoReviewSchema).safeParse(data.content);
  if (!parsed.success) throw new ApiError({ kind: 'unknown', message: 'Unexpected response from the server.', cause: parsed.error });
  return {
    ...data,
    content: parsed.data.map(
      (row): PhotoReview => ({
        ...row,
        imageUrl: row.imageUrl ?? null,
        reason: row.reason ?? null,
        user: row.user ?? null,
        reviewer: { type: row.reviewer.type, id: row.reviewer.id, name: row.reviewer.name ?? null },
      }),
    ),
  };
}

/** GET /api/admin/moderators/{id} (MANAGER, MODERATOR). There is no "me" endpoint: the id comes from the session. */
export async function getModerator(id: number, signal?: AbortSignal): Promise<StaffProfile> {
  const { data } = await http.get<StaffProfile>(`/api/admin/moderators/${id}`, { signal });
  return data;
}
