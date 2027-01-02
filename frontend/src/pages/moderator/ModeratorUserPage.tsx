import { useQuery } from '@tanstack/react-query';
import { Link, useLocation, useNavigate, useParams } from 'react-router';
import { ApiError } from '@/api/errors';
import { getUserProfile } from '@/api/userApi';
import { Button } from '@/components/common/Button';
import { ImageGallery } from '@/components/common/ImageGallery';
import { EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews';
import { ProfileDetails } from '@/components/dating/ProfileDetails';
import { ModerationActions } from '@/components/staff/ModerationActions';
import { ResetTwoFactorButton } from '@/components/staff/ResetTwoFactorButton';
import { t } from '@/i18n';
import { Role } from '@/types/enums';
import { approvedImages } from '@/features/media/images';
import { usePageTitle } from '@/hooks/usePageTitle';
import { useStaffArea } from '@/features/staff/useStaffArea';
import type { UserAdmin } from '@/types/account';
import { getMemberReview } from '@/features/moderation/moderationApi';
import { ACCOUNT_DECISIONS, BAN_REASONS, reasonLabel } from '@/features/moderation/reasons';
import { displayName, formatDateTime, fullName } from '@/utils/format';

/** The list pages pass the admin DTO along in router state; anything else is ignored. */
function readAdminState(state: unknown): UserAdmin | null {
  if (typeof state !== 'object' || state === null || !('admin' in state)) return null;
  const admin = (state as { admin: unknown }).admin;
  if (typeof admin !== 'object' || admin === null) return null;
  const candidate = admin as Partial<UserAdmin>;
  return typeof candidate.id === 'number' && typeof candidate.approved === 'boolean' && typeof candidate.banned === 'boolean' ? (candidate as UserAdmin) : null;
}

export function ModeratorUserPage() {
  const { routes, isModerator } = useStaffArea();
  const { userId } = useParams();
  const id = userId !== undefined && /^\d+$/.test(userId) ? Number(userId) : null;
  const location = useLocation();
  const navigate = useNavigate();
  usePageTitle(t('Review person'));

  // The lists pass their row along, so the state shows at once; the review brings the current one and the history.
  const fromList = readAdminState(location.state);
  const review = useQuery({
    queryKey: ['moderation', 'member', id],
    queryFn: ({ signal }) => getMemberReview(id ?? 0, signal),
    enabled: id !== null,
  });
  const admin = review.data?.member ?? (fromList?.id === id ? fromList : null);

  const profile = useQuery({
    queryKey: ['user', id],
    queryFn: ({ signal }) => getUserProfile(id ?? 0, signal),
    enabled: id !== null,
    retry: false,
  });

  const back =
    location.key !== 'default' ? (
      <Button variant="ghost" onClick={() => navigate(-1)}>
        {t('← Back')}
      </Button>
    ) : (
      <Link to={routes.home} className="btn btn--ghost">
        {t('← Overview')}
      </Link>
    );

  let content;
  if (id === null || (profile.error instanceof ApiError && profile.error.status === 404)) {
    content = <EmptyState title={t("This profile isn't available")} />;
  } else if (profile.isPending) {
    content = <LoadingState label={t('Loading profile')} />;
  } else if (profile.isError) {
    content = <ErrorState error={profile.error} onRetry={() => void profile.refetch()} fallback={t("We couldn't load this profile.")} />;
  } else {
    const person = profile.data;
    const name = displayName(person);
    const age = person.age;
    // The admin DTO lists every image (including ones still awaiting review); the public profile lists approved ones.
    const images = admin?.images && admin.images.length > 0 ? admin.images : approvedImages(person.images);
    const label = fullName(person) || person.username;

    content = (
      <div className="profile">
        <ImageGallery images={images} name={name} />
        <div className="profile__main">
          <h1 className="page__title">{age === null ? label : `${label}, ${age}`}</h1>
          <p className="profile__location">@{person.username}{admin?.email ? ` \u00b7 ${admin.email}` : ''}</p>

          {admin ? (
            <>
              <p className="badges">
                <span className={admin.approved ? 'badge badge--ok' : 'badge badge--wait'}>{admin.approved ? t('Approved') : t('Awaiting approval')}</span>
                {admin.banned &&  <span className="badge badge--bad">{t('Banned')}</span>}
              </p>
              <div className="profile__actions">
                <ModerationActions user={admin} name={label} />
                {!isModerator && <ResetTwoFactorButton accountType={Role.USER} id={person.id} name={label} />}
              </div>
            </>
          ) : review.isError ? (
            <ErrorState error={review.error} onRetry={() => void review.refetch()} fallback={t("We couldn't load the account status.")} />
          ) : (
            <LoadingState label={t('Loading the account status')} />
          )}

          {review.data && review.data.decisions.length > 0 && (
            <section className="profile__section" aria-labelledby="decisions-heading">
              <h2 id="decisions-heading" className="profile__heading">
                {t('Decisions about this account')}
              </h2>
              <ul className="decisions">
                {review.data.decisions.map((entry) => (
                  <li key={entry.id}>
                    <strong>{ACCOUNT_DECISIONS[entry.decision]}</strong>
                    {entry.reason && `: ${reasonLabel(BAN_REASONS, entry.reason)}`}
                    <span className="person__meta">
                      {' '}
                      {entry.reviewer.name ?? `${entry.reviewer.type === 'MANAGER' ? t('Manager') : t('Moderator')} #${entry.reviewer.id}`} · {formatDateTime(entry.decidedAt)}
                    </span>
                  </li>
                ))}
              </ul>
            </section>
          )}

          <ProfileDetails profile={person} />
        </div>
      </div>
    );
  }

  return (
    <div className="container page">
      <div className="page__back">{back}</div>
      {content}
    </div>
  );
}
