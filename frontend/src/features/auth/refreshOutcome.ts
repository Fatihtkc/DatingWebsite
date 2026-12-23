import type { ApiError } from '@/api/errors';

/**
 * Whether a failed POST /api/auth/refresh means the session is definitely over (log out) rather than
 * "unknown, keep the session and retry later".
 *
 * The backend answers every refused token (unknown, expired, reused, revoked, account deleted or locked) with
 * 401 INVALID_REFRESH_TOKEN and one message (Phase 4; it used to be a 500, which kept dead sessions in an
 * "error" state). Any other 4xx except 429 is also final. Network failures, timeouts, 5xx and 429 are not:
 * the token may still be good.
 */
export function isRefreshRejected(error: ApiError): boolean {
  const status = error.status ?? 0;
  return error.kind === 'http' && status >= 400 && status < 500 && status !== 429;
}
