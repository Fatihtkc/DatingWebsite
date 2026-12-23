import { http } from '@/api/axiosInstance';
import { env } from '@/config/env';

/**
 * Every stored image URL is /uploads/<uuid>.jpg|png since Phase 7 (staff photos were absolute before V7; such
 * URLs still resolve). Approved member photos load in a plain <img>; pending ones, complaint evidence and staff
 * photos need the bearer token, so ProfileImage falls back to fetchImageAsBlobUrl for them.
 */
export function resolveMediaUrl(url: string): string {
  if (/^https?:\/\//i.test(url)) return url;
  return `${env.apiBaseUrl}${url.startsWith('/') ? '' : '/'}${url}`;
}

const blobUrls = new Map<string, Promise<string>>();

/**
 * Fetches an image with the bearer token and returns an object URL. Only for the API's own origin,
 * so the token is never sent anywhere else. Needed for /uploads files that are not public (Phase 7: pending
 * photos for their owner, evidence and staff photos for staff), because an <img> tag cannot send an
 * Authorization header.
 */
export function fetchImageAsBlobUrl(absoluteUrl: string): Promise<string> {
  if (!absoluteUrl.startsWith(env.apiBaseUrl)) return Promise.reject(new Error('Not an API URL.'));
  let cached = blobUrls.get(absoluteUrl);
  if (!cached) {
    cached = http
      .get<Blob>(absoluteUrl, { responseType: 'blob' })
      .then((response) => URL.createObjectURL(response.data))
      .catch((error: unknown) => {
        blobUrls.delete(absoluteUrl); // allow a later retry
        throw error;
      });
    blobUrls.set(absoluteUrl, cached);
  }
  return cached;
}

/**
 * True only for a file this backend stored and serves (MediaUrls on the server: `/uploads/<uuid>.jpg|png`,
 * relative). Anything else — an absolute or foreign URL in particular — must never be loaded as an image,
 * because the browser would fetch it from wherever it points (root issue S6: a chat message flagged isImage
 * carries its URL in `content`, written by the sender).
 */
export function isStoredUpload(url: string | null | undefined): url is string {
  return typeof url === 'string' && /^\/uploads\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(jpg|png)$/i.test(url);
}
