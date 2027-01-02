import { t } from '@/i18n';
import { Icon } from './Icon';

/** A moderator compared a live selfie with this person's photos. */
export function VerifiedBadge() {
  return (
    <span className="badge badge--ok badge--verified">
      <Icon name="shield" className="icon icon--small" />
      {t('Verified')}
    </span>
  );
}
