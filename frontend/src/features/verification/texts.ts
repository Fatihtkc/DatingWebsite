import type { Choice } from '@/features/moderation/reasons';
import { t } from '@/i18n';
import type { VerificationPose, VerificationRejectionReason } from '@/types/enums';

/** What the member is asked to do, and what the moderator checks. */
export const POSES: Record<VerificationPose, string> = {
  THUMBS_UP: t('Give a thumbs up next to your face'),
  PEACE_SIGN: t('Make a peace sign (two fingers) next to your face'),
  THREE_FINGERS: t('Hold up three fingers next to your face'),
  HAND_ON_CHIN: t('Rest your hand on your chin'),
  HAND_ON_HEAD: t('Put one hand on top of your head'),
  TOUCH_EAR: t('Touch one of your ears'),
};

/** For the moderator. */
export const VERIFICATION_REASONS: readonly Choice<VerificationRejectionReason>[] = [
  { value: 'WRONG_POSE', label: t('Not the pose that was asked for') },
  { value: 'FACE_NOT_VISIBLE', label: t('Face not clearly visible') },
  { value: 'DIFFERENT_PERSON', label: t('Not the person in the photos') },
  { value: 'NOT_A_LIVE_PHOTO', label: t('A picture of a picture or a screen') },
];

/** For the member. */
export const REJECTION_TEXTS: Record<VerificationRejectionReason, string> = {
  WRONG_POSE: t("The pose wasn't the one we asked for."),
  FACE_NOT_VISIBLE: t("Your face wasn't clearly visible."),
  DIFFERENT_PERSON: t("The person didn't look like the one in your photos."),
  NOT_A_LIVE_PHOTO: t('It looked like a picture of a picture or a screen.'),
};
