import { t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import { NotificationType } from '@/types/enums';

/**
 * Where a notification leads. `relatedEntityId` is a like, match or message id, which no page can
 * open directly, so each type leads to the list that contains the thing it is about. A like is
 * anonymous ("Someone likes you!"), so it leads to Discover.
 */
export function notificationTarget(type: NotificationType): { to: string; label: string } {
  switch (type) {
    case NotificationType.NEW_MATCH:
      return { to: APP_ROUTES.matches, label: t('View matches') };
    case NotificationType.NEW_MESSAGE:
      return { to: APP_ROUTES.conversations, label: t('Open messages') };
    case NotificationType.NEW_LIKE:
      return { to: APP_ROUTES.discover, label: t('Go to Discover') };
    case NotificationType.PHOTO_REJECTED:
      return { to: APP_ROUTES.editProfile, label: t('Open my photos') };
    case NotificationType.VERIFICATION_APPROVED:
    case NotificationType.VERIFICATION_REJECTED:
      return { to: APP_ROUTES.profile, label: t('Open my profile') };
  }
}
