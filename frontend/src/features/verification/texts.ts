import type { Choice } from '@/features/moderation/reasons';
import type { VerificationPose, VerificationRejectionReason } from '@/types/enums';

/** What the member is asked to do, and what the moderator checks. */
export const POSES: Record<VerificationPose, string> = {
  THUMBS_UP: 'Give a thumbs up next to your face',
  PEACE_SIGN: 'Make a peace sign (two fingers) next to your face',
  THREE_FINGERS: 'Hold up three fingers next to your face',
  HAND_ON_CHIN: 'Rest your hand on your chin',
  HAND_ON_HEAD: 'Put one hand on top of your head',
  TOUCH_EAR: 'Touch one of your ears',
};

/** For the moderator. */
export const VERIFICATION_REASONS: readonly Choice<VerificationRejectionReason>[] = [
  { value: 'WRONG_POSE', label: 'Not the pose that was asked for' },
  { value: 'FACE_NOT_VISIBLE', label: 'Face not clearly visible' },
  { value: 'DIFFERENT_PERSON', label: 'Not the person in the photos' },
  { value: 'NOT_A_LIVE_PHOTO', label: 'A picture of a picture or a screen' },
];

/** For the member. */
export const REJECTION_TEXTS: Record<VerificationRejectionReason, string> = {
  WRONG_POSE: "The pose wasn't the one we asked for.",
  FACE_NOT_VISIBLE: "Your face wasn't clearly visible.",
  DIFFERENT_PERSON: "The person didn't look like the one in your photos.",
  NOT_A_LIVE_PHOTO: 'It looked like a picture of a picture or a screen.',
};
