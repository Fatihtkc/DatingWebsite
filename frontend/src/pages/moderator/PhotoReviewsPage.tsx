import { useInfiniteQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { listPhotoReviews } from '@/features/moderation/moderationApi';
import { PHOTO_REASONS, reasonLabel } from '@/features/moderation/reasons';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import type { PhotoReview, PhotoStatus } from '@/types/account';
import { formatDateTime, nextPageParam } from '@/utils/format';

const STATUS: Record<PhotoStatus, { label: string; badge: string }> = {
  APPROVED: { label: t('Approved'), badge: 'badge badge--ok' },
  REJECTED: { label: t('Rejected'), badge: 'badge badge--bad' },
  PENDING: { label: t('Awaiting review'), badge: 'badge badge--wait' },
};

function reviewerName(review: PhotoReview): string {
  const role = `${review.reviewer.type === 'MANAGER' ? t('manager') : t('moderator')} #${review.reviewer.id}`;
  return review.reviewer.name ? `${review.reviewer.name} (${role})` : role;
}

function ReviewRow({ review }: { review: PhotoReview }) {
  const { routes } = useStaffArea();
  const owner = review.user?.firstName || review.user?.username || t('Unknown member');
  const ownerId = review.user?.id ?? null;
  const status = STATUS[review.decision];
  return (
    <li className="person">
      <span className="person__photo">
        {/* Served while the photo exists and is not rejected; otherwise the placeholder shows. */}
        <ProfileImage src={review.imageUrl} alt={t('Photo {index}', { index: review.imageId })} initial="" />
      </span>
      <div className="person__body">
        <h2 className="person__name">
          <span className={status.badge}>{status.label}</span> {t('Photo #{id}', { id: review.imageId })} ·{' '}
          {ownerId !== null ? <Link to={routes.user(ownerId)}>{owner}</Link> : owner}
        </h2>
        <p className="person__meta">
          {[
            reasonLabel(PHOTO_REASONS, review.reason),
            t('By {name}', { name: reviewerName(review) }),
            formatDateTime(review.reviewedAt),
            t('before: {status}', { status: STATUS[review.previousStatus].label }),
          ]
            .filter(Boolean)
            .join(' · ')}
        </p>
      </div>
    </li>
  );
}

/** V14: every moderator decision on a member photo, newest first (moderators and managers). */
export function PhotoReviewsPage() {
  usePageTitle(t('Photo review history'));
  const { routes } = useStaffArea();
  const reviews = useInfiniteQuery({
    queryKey: ['moderation', 'photo-reviews'],
    queryFn: ({ pageParam, signal }) => listPhotoReviews({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = reviews.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">{t('Photo review history')}</h1>
      <p className="form-note">
        {t('Every approval and rejection of a member photo, newest first, with who decided and when. Entries stay when a member deletes the photo and are removed with the member’s account.')}
      </p>
      <p>
        <Link to={routes.pendingImages}>{t('Back to photos awaiting review')}</Link>
      </p>
      {reviews.isPending ? (
        <ListSkeleton label={t('Loading')} />
      ) : reviews.isError ? (
        <ErrorState error={reviews.error} onRetry={() => void reviews.refetch()} fallback={t("We couldn't load the history.")} />
      ) : items.length === 0 ? (
        <EmptyState title={t('No decisions yet')} />
      ) : (
        <>
          <ul className="people">
            {items.map((review) => (
              <ReviewRow key={review.id} review={review} />
            ))}
          </ul>
          <LoadMore hasMore={reviews.hasNextPage} loading={reviews.isFetchingNextPage} onClick={() => void reviews.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
