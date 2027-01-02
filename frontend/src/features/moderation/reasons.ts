import type { AccountDecisionType, BanReason, ComplaintResolution, PhotoRejectionReason } from '@/types/enums';

/** Fixed reasons for moderation decisions (V17), in the order they are offered. The server accepts nothing else. */
export interface Choice<T extends string> {
  value: T;
  label: string;
}

export const PHOTO_REASONS: readonly Choice<PhotoRejectionReason>[] = [
  { value: 'NO_CLEAR_FACE', label: 'Face not clearly visible' },
  { value: 'SOMEONE_ELSE', label: 'Seems to show someone else' },
  { value: 'NUDITY', label: 'Nudity or sexual content' },
  { value: 'VIOLENCE', label: 'Violence, weapons or hateful content' },
  { value: 'MINOR_IN_PHOTO', label: 'Shows a child' },
  { value: 'CONTACT_DETAILS', label: 'Contact details, links or advertising' },
  { value: 'LOW_QUALITY', label: 'Too blurry, dark or small' },
  { value: 'OTHER', label: 'Breaks another photo rule' },
];

export const BAN_REASONS: readonly Choice<BanReason>[] = [
  { value: 'FAKE_PROFILE', label: 'Fake profile or impersonation' },
  { value: 'HARASSMENT', label: 'Harassment or threats' },
  { value: 'INAPPROPRIATE_CONTENT', label: 'Inappropriate photos or messages' },
  { value: 'SCAM', label: 'Fraud or asking for money' },
  { value: 'SPAM', label: 'Spam or advertising' },
  { value: 'UNDERAGE', label: 'Under 18' },
  { value: 'OTHER', label: 'Breaks another community rule' },
];

export const COMPLAINT_OUTCOMES: readonly Choice<ComplaintResolution>[] = [
  { value: 'ACTION_TAKEN', label: 'Action taken' },
  { value: 'NO_VIOLATION', label: 'No rule was broken' },
  { value: 'NOT_ENOUGH_EVIDENCE', label: 'Not enough evidence' },
  { value: 'DUPLICATE', label: 'Already handled in another complaint' },
];

export const ACCOUNT_DECISIONS: Record<AccountDecisionType, string> = {
  APPROVED: 'Approved',
  BANNED: 'Banned',
  BAN_LIFTED: 'Ban lifted',
};

/** The label of a stored value, or null when there is none (decisions from before reasons were recorded). */
export function reasonLabel<T extends string>(choices: readonly Choice<T>[], value: T | null | undefined): string | null {
  return choices.find((choice) => choice.value === value)?.label ?? null;
}
