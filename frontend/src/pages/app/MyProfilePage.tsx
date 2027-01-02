import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { getMyImages, getMyProfile } from '@/api/userApi';
import { ImageGallery } from '@/components/common/ImageGallery';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { ProfileDetails } from '@/components/dating/ProfileDetails';
import { approvedImages } from '@/features/media/images';
import { VerificationCard } from '@/features/verification/VerificationCard';
import { usePageTitle } from '@/hooks/usePageTitle';
import { plural, rich, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import { displayName } from '@/utils/format';

export function MyProfilePage() {
  usePageTitle(t('My profile'));
  const profile = useQuery({ queryKey: ['my-profile'], queryFn: ({ signal }) => getMyProfile(signal) });
  // The owner also sees photos still under review (served to them only); rejected ones have no file any more.
  const own = useQuery({ queryKey: ['my-images'], queryFn: ({ signal }) => getMyImages(signal) });

  if (profile.isPending) return <div className="container page"><LoadingState label={t('Loading your profile')} /></div>;
  if (profile.isError) {
    return (
      <div className="container page">
        <ErrorState error={profile.error} onRetry={() => void profile.refetch()} fallback={t("We couldn't load your profile.")} />
      </div>
    );
  }

  const me = profile.data;
  const name = displayName(me);
  const age = me.age;
  const ownImages = own.data ?? approvedImages(me.images);
  const images = ownImages.flatMap((image) => (image.imageUrl && image.moderationStatus !== 'REJECTED' ? [{ ...image, imageUrl: image.imageUrl }] : []));
  const pending = ownImages.filter((image) => image.moderationStatus === 'PENDING').length;
  const rejected = ownImages.filter((image) => image.moderationStatus === 'REJECTED').length;

  return (
    <div className="container page">
      <div className="profile">
        <div className="profile__side">
          <ImageGallery images={images} name={name} />
          {images.length === 0 && (
            <p className="form-note">
              {rich('No photos yet. {link} so people can see you.', { link: <Link to={APP_ROUTES.editProfile}>{t('Add a photo')}</Link> })}
            </p>
          )}
          {pending > 0 && (
            <p className="form-note" role="status">
              <span className="badge badge--wait">{t('Under review')}</span> {' '}
              {plural(
                pending,
                '1 photo is waiting for a moderator. Only you can see it until then.',
                '{count} photos are waiting for a moderator. Only you can see them until then.',
              )}
            </p>
          )}
          {rejected > 0 && (
            <p className="form-note">
              {plural(rejected, '1 photo was not accepted and removed.', '{count} photos were not accepted and removed.')}{' '}
              <Link to={APP_ROUTES.editProfile}>{t('Choose another')}</Link>
            </p>
          )}
        </div>
        <div className="profile__main">
          <h1 className="page__title">{age === null ? name : `${name}, ${age}`}</h1>
          {me.location && <p className="profile__location">{me.location}</p>}
          <div className="profile__actions">
            <Link to={APP_ROUTES.editProfile} className="btn btn--primary">
              {t('Edit profile')}
            </Link>
            <Link to={APP_ROUTES.user(me.id)} className="btn btn--secondary">
              {t('See how others see it')}
            </Link>
          </div>
          <VerificationCard />
          <ProfileDetails profile={me} />
        </div>
      </div>
    </div>
  );
}
