import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, ErrorState, LoadingState, LoadMore } from '@/components/common/StateViews';
import { approveImage, listPendingImages, rejectImage } from '@/features/moderation/moderationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { PHOTO_REASONS } from '@/features/moderation/reasons';
import { ReasonPicker } from '@/components/staff/ReasonPicker';
import type { PendingImage } from '@/types/account';
import type { PhotoRejectionReason } from '@/types/enums';
import { nextPageParam } from '@/utils/format';

type Decision = 'approve' | 'reject';

const DECISIONS: Record<Decision, { title: string; label: string; fallback: string; explanation: string }> = {
  approve: {
    title: 'Approve this photo?',
    label: 'Approve',
    fallback: "We couldn't approve the photo.",
    explanation: 'The photo becomes visible on the person\u2019s profile.',
  },
  reject: {
    title: 'Reject this photo?',
    label: 'Reject',
    fallback: "We couldn't reject the photo.",
    explanation:
      'The photo is removed for good: it stops being shown at once and its file is deleted. The person is told the reason. Copies a browser already cached while it was approved can show for up to an hour.',
  },
};

function PendingImageRow({ image }: { image: PendingImage }) {
  // V14: only moderators decide (the server answers 403 to managers); managers see the queue.
  const { routes, isModerator } = useStaffArea();
  const queryClient = useQueryClient();
  const [decision, setDecision] = useState<Decision | null>(null);
  const [reason, setReason] = useState<PhotoRejectionReason | null>(null);
  const decide = useMutation({
    mutationFn: (choice: Decision) => (choice === 'approve' ? approveImage(image.id) : rejectImage(image.id, reason!)),
    onSuccess: () => {
      setDecision(null);
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
    },
  });
  const userId = image.user?.id ?? null;
  const owner = image.user?.firstName || image.user?.username || null;
  const copy = decision ? DECISIONS[decision] : null;

  return (
    <li className="review-image">
      <div className="review-image__photo">
        <ProfileImage src={image.imageUrl} alt={`Photo ${image.id} awaiting review`} initial="" />
      </div>
      <div className="review-image__body">
        <p>{owner ? `Uploaded by ${owner}` : 'Uploader unknown'}</p>
        {userId !== null && (
          <Link to={routes.user(userId)} className="btn btn--ghost">
            View profile
          </Link>
        )}
        {isModerator && (
          <>
            <Button onClick={() => setDecision('approve')}>Approve</Button>
            <Button variant="secondary" onClick={() => setDecision('reject')}>
              Reject
            </Button>
          </>
        )}
      </div>
      <ConfirmDialog
        open={copy !== null}
        title={copy?.title ?? ''}
        confirmLabel={copy?.label ?? ''}
        destructive={decision === 'reject'}
        busy={decide.isPending}
        confirmDisabled={decision === 'reject' && reason === null}
        error={decide.isError && copy ? toUserMessage(decide.error, copy.fallback) : null}
        onConfirm={() => {
          if (decision) decide.mutate(decision);
        }}
        onCancel={() => {
          if (!decide.isPending) {
            setDecision(null);
            setReason(null);
            decide.reset();
          }
        }}
      >
        <p>{copy?.explanation}</p>
        {decision === 'reject' && <ReasonPicker legend="Why is it rejected?" choices={PHOTO_REASONS} value={reason} onChange={setReason} />}
      </ConfirmDialog>
    </li>
  );
}

export function PendingImagesPage() {
  usePageTitle('Photos awaiting review');
  const { routes, isModerator } = useStaffArea();
  const pending = useInfiniteQuery({
    queryKey: ['moderation', 'pending-images'],
    queryFn: ({ pageParam, signal }) => listPendingImages({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = pending.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">Photos awaiting review</h1>
      <p className="form-note">
        New profile photos wait here until a moderator looks at them. Approve shows the photo on the profile; reject removes it for good. Every decision is
        recorded with who made it and when.
      </p>
      {!isModerator && <p className="form-note">Approving and rejecting photos is done by a moderator.</p>}
      <p>
        <Link to={routes.photoReviews}>See the review history</Link>
      </p>
      {pending.isPending ? (
        <LoadingState label="Loading" />
      ) : pending.isError ? (
        <ErrorState error={pending.error} onRetry={() => void pending.refetch()} fallback="We couldn't load the photos." />
      ) : items.length === 0 ? (
        <EmptyState title="Nothing to review" />
      ) : (
        <>
          <ul className="review-images">
            {items.map((image) => (
              <PendingImageRow key={image.id} image={image} />
            ))}
          </ul>
          <LoadMore hasMore={pending.hasNextPage} loading={pending.isFetchingNextPage} onClick={() => void pending.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
