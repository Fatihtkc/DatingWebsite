import { t } from '@/i18n';
import type { AccountDecisionType, BanReason, ComplaintResolution, PhotoRejectionReason } from '@/types/enums';

/** Fixed reasons for moderation decisions (V17), in the order they are offered. The server accepts nothing else. */
export interface Choice<T extends string> {
  value: T;
  label: string;
}

export const PHOTO_REASONS: readonly Choice<PhotoRejectionReason>[] = [
  { value: 'NO_CLEAR_FACE', label: t('Face not clearly visible') },
  { value: 'SOMEONE_ELSE', label: t('Seems to show someone else') },
  { value: 'NUDITY', label: t('Nudity or sexual content') },
  { value: 'VIOLENCE', label: t('Violence, weapons or hateful content') },
  { value: 'MINOR_IN_PHOTO', label: t('Shows a child') },
  { value: 'CONTACT_DETAILS', label: t('Contact details, links or advertising') },
  { value: 'LOW_QUALITY', label: t('Too blurry, dark or small') },
  { value: 'OTHER', label: t('Breaks another photo rule') },
];

export const BAN_REASONS: readonly Choice<BanReason>[] = [
  { value: 'FAKE_PROFILE', label: t('Fake profile or impersonation') },
  { value: 'HARASSMENT', label: t('Harassment or threats') },
  { value: 'INAPPROPRIATE_CONTENT', label: t('Inappropriate photos or messages') },
  { value: 'SCAM', label: t('Fraud or asking for money') },
  { value: 'SPAM', label: t('Spam or advertising') },
  { value: 'UNDERAGE', label: t('Under 18') },
  { value: 'OTHER', label: t('Breaks another community rule') },
];

export const COMPLAINT_OUTCOMES: readonly Choice<ComplaintResolution>[] = [
  { value: 'ACTION_TAKEN', label: t('Action taken') },
  { value: 'NO_VIOLATION', label: t('No rule was broken') },
  { value: 'NOT_ENOUGH_EVIDENCE', label: t('Not enough evidence') },
  { value: 'DUPLICATE', label: t('Already handled in another complaint') },
];

export const ACCOUNT_DECISIONS: Record<AccountDecisionType, string> = {
  APPROVED: t('Approved'),
  BANNED: t('Banned'),
  BAN_LIFTED: t('Ban lifted'),
};

/** The label of a stored value, or null when there is none (decisions from before reasons were recorded). */
export function reasonLabel<T extends string>(choices: readonly Choice<T>[], value: T | null | undefined): string | null {
  return choices.find((choice) => choice.value === value)?.label ?? null;
}
