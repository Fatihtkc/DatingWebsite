import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { VerificationPose, VerificationRejectionReason, VerificationStatus } from '@/types/enums';
import type { ImageDto } from '@/types/social';

/** VerificationDTO: where the member stands. `status` is the latest attempt, null when there was none. */
export interface Verification {
  verified: boolean;
  status: VerificationStatus | null;
  /** While STARTED. */
  pose: VerificationPose | null;
  expiresAt: string | null;
  rejectionReason: VerificationRejectionReason | null;
}

/** PendingVerificationDTO: one selfie waiting for a moderator, with the approved photos to compare it with. */
export interface PendingVerification {
  id: number;
  pose: VerificationPose;
  selfieUrl: string;
  submittedAt: string;
  user: { id: number; username: string | null; firstName: string | null };
  photos: ImageDto[];
}

/** GET /api/users/me/verification */
export async function getMyVerification(signal?: AbortSignal): Promise<Verification> {
  const { data } = await http.get<Verification>('/api/users/me/verification', { signal });
  return data;
}

/**
 * POST /api/users/me/verification: picks a pose (a new one each time), valid for 15 minutes. 409 ALREADY_VERIFIED,
 * VERIFICATION_PENDING or PHOTO_REQUIRED (no approved photo to compare with).
 */
export async function startVerification(): Promise<Verification> {
  const { data } = await http.post<Verification>('/api/users/me/verification');
  return data;
}

/** POST /api/users/me/verification/selfie, multipart `image`. 409 VERIFICATION_NOT_STARTED when the pose is too old. */
export async function submitSelfie(selfie: Blob): Promise<Verification> {
  const form = new FormData();
  form.append('image', selfie, 'selfie.jpg');
  const { data } = await http.post<Verification>('/api/users/me/verification/selfie', form, { timeout: 120_000 });
  return data;
}

/** GET /api/moderation/verifications (MODERATOR, MANAGER), oldest first. */
export async function listVerifications(params: PageParams, signal?: AbortSignal): Promise<Page<PendingVerification>> {
  const { data } = await http.get<Page<PendingVerification>>('/api/moderation/verifications', { params, signal });
  return data;
}

/** PUT /api/moderation/verifications/{id}/approve (MODERATOR), 204. The selfie is deleted and the badge appears. */
export async function approveVerification(id: number): Promise<void> {
  await http.put(`/api/moderation/verifications/${id}/approve`);
}

/** PUT /api/moderation/verifications/{id}/reject {reason} (MODERATOR), 204. The selfie is deleted; the member is told why. */
export async function rejectVerification(id: number, reason: VerificationRejectionReason): Promise<void> {
  await http.put(`/api/moderation/verifications/${id}/reject`, { reason });
}
