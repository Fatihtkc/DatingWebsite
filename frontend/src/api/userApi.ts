import type { ImageDto, OwnImage } from '@/types/social';
import type { PublicProfile, UserProfile } from '@/types/user';
import { http } from './axiosInstance';

const UPLOAD_TIMEOUT_MS = 120_000; // up to 25 MB; the default 20 s is too short on a slow connection

/** GET /api/users/profile: the signed-in user's own profile (USER accounts only; staff ids live in other tables). */
export async function getMyProfile(signal?: AbortSignal): Promise<UserProfile> {
  const { data } = await http.get<UserProfile>('/api/users/profile', { signal });
  return data;
}

/**
 * UploadedImagesResponseDTO is `{ accepted: ImageDTO[], rejected: RejectedFile[] }`. The RejectedFile
 * record (BatchUploadResult) was not supplied, so only the counts are relied upon.
 */
export interface UploadedImages {
  accepted: number;
  rejected: number;
}

/**
 * POST /api/users/me/images. REPLACES every image the user already has with this batch.
 * Limits enforced by the backend: JPG/PNG only, 5 MB each, 10 files, 25 MB total.
 */
export async function uploadMyImages(files: readonly File[], signal?: AbortSignal): Promise<UploadedImages> {
  const body = new FormData();
  for (const file of files) body.append('images', file); // do not set Content-Type: the browser adds the boundary

  const { data } = await http.post<{ accepted?: unknown; rejected?: unknown }>('/api/users/me/images', body, {
    signal,
    timeout: UPLOAD_TIMEOUT_MS,
  });
  return {
    accepted: Array.isArray(data.accepted) ? data.accepted.length : 0,
    rejected: Array.isArray(data.rejected) ? data.rejected.length : 0,
  };
}

/**
 * GET /api/users/{id}. A member gets a PublicProfile (age, no date of birth) and 404 USER_NOT_FOUND for anyone
 * missing, unapproved, banned or blocked either way (Phase 6a). Staff get the full profile of any member.
 */
export async function getUserProfile(id: number, signal?: AbortSignal): Promise<PublicProfile> {
  const { data } = await http.get<PublicProfile>(`/api/users/${id}`, { signal });
  return data;
}

/**
 * GET /api/users/me/images (USER): every own photo with its status (Phase 7). APPROVED and PENDING carry their
 * URL (a pending file is served only to its owner and staff, so it loads through the authenticated fallback);
 * REJECTED ones have imageUrl null because their file was deleted.
 */
export async function getMyImages(signal?: AbortSignal): Promise<OwnImage[]> {
  const { data } = await http.get<OwnImage[]>('/api/users/me/images', { signal });
  return data;
}

/** GET /api/users/{id}/images: approved images only. */
export async function getUserImages(id: number, signal?: AbortSignal): Promise<ImageDto[]> {
  const { data } = await http.get<ImageDto[]>(`/api/users/${id}/images`, { signal });
  return data;
}
