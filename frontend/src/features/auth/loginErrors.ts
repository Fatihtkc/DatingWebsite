import { t } from '@/i18n';
import type { BanReason } from '@/types/enums';
import { normalizeApiError, toUserMessage } from '@/api/errors';

/** What a banned member reads, by ban reason (V17). */
const BAN_TEXTS: Record<BanReason, string> = {
  FAKE_PROFILE: t('a fake profile or pretending to be someone else'),
  HARASSMENT: t('harassment or threats'),
  INAPPROPRIATE_CONTENT: t('inappropriate photos or messages'),
  SCAM: t('fraud or asking for money'),
  SPAM: t('spam or advertising'),
  UNDERAGE: t('being under 18'),
  OTHER: t('breaking the community rules'),
};

function bannedMessage(reason: string | null): string {
  return reason !== null && Object.hasOwn(BAN_TEXTS, reason)
    ? t('This account has been suspended for {reason}. If you think this is a mistake, you can appeal below.', { reason: BAN_TEXTS[reason as BanReason] })
    : t('This account has been suspended. If you think this is a mistake, you can appeal below.');
}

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
        return t("That email and password don't match. Check them and try again.");
      case 'ACCOUNT_BANNED':
        return bannedMessage(apiError.reason);
      case 'TOO_MANY_LOGIN_ATTEMPTS':
        return t('Too many failed attempts. Wait 15 minutes, then try again.');
      case 'RATE_LIMITED':
        return t('Too many attempts in a short time. Wait a minute, then try again.');
    }
  }

  return toUserMessage(apiError, t("We couldn't log you in. Please try again."));
}
