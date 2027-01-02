import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { ProfileImage } from '@/components/common/ProfileImage';
import { VerifiedBadge } from '@/components/common/VerifiedBadge';
import { approvedImages } from '@/features/media/images';
import { BAN_REASONS, reasonLabel } from '@/features/moderation/reasons';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { plural, t } from '@/i18n';
import type { UserAdmin } from '@/types/account';
import { adminName } from '@/utils/format';

/** One person in a moderation list. Admin DTOs carry every image (not only approved ones), which is what a reviewer needs. */
export function UserReviewCard({ user, actions }: { user: UserAdmin; actions: ReactNode }) {
  const { routes } = useStaffArea();
  const name = adminName(user);
  const photo = approvedImages(user.images)[0];

  return (
    <li className="person">
      <span className="person__photo">
        <ProfileImage src={photo?.imageUrl} alt="" initial={name} />
      </span>
      <div className="person__body">
        <h2 className="person__name">
          <Link to={routes.user(user.id)} state={{ admin: user }}>
            {name}
          </Link>
        </h2>
        <p className="person__meta">
          @{user.username}
          {user.email ? ` \u00b7 ${user.email}` : ''}
        </p>
        <p className="badges">
          <span className={user.approved ? 'badge badge--ok' : 'badge badge--wait'}>{user.approved ? t('Approved') : t('Awaiting approval')}</span>
          {user.verified && <VerifiedBadge />}
          {user.banned &&  <span className="badge badge--bad">{t('Banned')}{reasonLabel(BAN_REASONS, user.banReason) && `: ${reasonLabel(BAN_REASONS, user.banReason)}`}</span>}
          {(user.images?.length ?? 0) > 0 && <span className="badge">{plural(user.images?.length ?? 0, '1 photo', '{count} photos')}</span>}
        </p>
      </div>
      <div className="person__actions">{actions}</div>
    </li>
  );
}
