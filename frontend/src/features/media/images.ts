import { t } from '@/i18n';
import { ModerationStatus } from '@/types/enums';
import type { ImageDto, OwnImage } from '@/types/social';

/** Keeps images that are approved (or carry no status). The backend already filters most responses. */
export function approvedImages(images: readonly ImageDto[] | null | undefined): ImageDto[] {
  return (images ?? []).filter(
    (image) => image.moderationStatus !== ModerationStatus.PENDING && image.moderationStatus !== ModerationStatus.REJECTED,
  );
}

/**
 * What to tell the owner about one of their own photos (Phase 7): nothing for an approved one, "Under review"
 * while staff look at it (visible to nobody else yet), "Rejected" once removed (its file is gone).
 */
export function ownPhotoStatus(status: OwnImage['moderationStatus']): string | null {
  if (status === ModerationStatus.PENDING) return t('Under review');
  if (status === ModerationStatus.REJECTED) return t('Rejected');
  return null;
}
