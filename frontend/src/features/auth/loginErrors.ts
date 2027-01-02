import { normalizeApiError, toUserMessage } from '@/api/errors';

/**
 * Text for a failed POST /api/auth/login, chosen by the backend's error code (Phase 4):
 * - 401 INVALID_CREDENTIALS: unknown e-mail or wrong password (deliberately one case);
 * - 403 ACCOUNT_BANNED: the password was right but the account is suspended;
 * - 429 TOO_MANY_LOGIN_ATTEMPTS: five wrong passwords for this e-mail from here, or fifteen from this address, in 15 min;
 * - 429 RATE_LIMITED: the per-IP request limit (5 per minute).
 * Anything else falls back to the generic text, so 5xx details never show.
 */
export function loginErrorMessage(error: unknown): string {
  const apiError = normalizeApiError(error);

  if (apiError.kind === 'http') {
    switch (apiError.code) {
      case 'INVALID_CREDENTIALS':
        return "That email and password don't match. Check them and try again.";
      case 'ACCOUNT_BANNED':
        return 'This account has been suspended. If you think this is a mistake, contact SoulM support.';
      case 'TOO_MANY_LOGIN_ATTEMPTS':
        return 'Too many failed attempts. Wait 15 minutes, then try again.';
      case 'RATE_LIMITED':
        return 'Too many attempts in a short time. Wait a minute, then try again.';
    }
  }

  return toUserMessage(apiError, "We couldn't log you in. Please try again.");
}
