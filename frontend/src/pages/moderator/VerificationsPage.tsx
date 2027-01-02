import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, ErrorState, LoadingState, LoadMore } from '@/components/common/StateViews';
import { ReasonPicker } from '@/components/staff/ReasonPicker';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { POSES, VERIFICATION_REASONS } from '@/features/verification/texts';
import { approveVerification, listVerifications, rejectVerification, type PendingVerification } from '@/features/verification/verificationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { rich, t } from '@/i18n';
import type { VerificationRejectionReason } from '@/types/enums';
import { formatDateTime, nextPageParam } from '@/utils/format';

function VerificationRow({ item }: { item: PendingVerification }) {
  const { routes, isModerator } = useStaffArea();
  const queryClient = useQueryClient();
  const [rejecting, setRejecting] = useState(false);
  const [reason, setReason] = useState<VerificationRejectionReason | null>(null);
  const refresh = () => void queryClient.invalidateQueries({ queryKey: ['moderation'] });
  const approve = useMutation({ mutationFn: () => approveVerification(item.id), onSuccess: refresh });
  const reject = useMutation({
    mutationFn: () => rejectVerification(item.id, reason!),
    onSuccess: () => {
      setRejecting(false);
      refresh();
    },
  });
  const name = item.user.firstName || item.user.username || t('Member {id}', { id: item.user.id });

  return (
    <li className="verification-row">
      <h2 className="verification-row__name">
        <Link to={routes.user(item.user.id)}>{name}</Link>
      </h2>
      <p>{rich('Asked for: {strong} · Sent {date}', { strong: <strong>{POSES[item.pose]}</strong>, date: formatDateTime(item.submittedAt) })}</p>
      <div className="verification-row__compare">
        <figure className="verification-row__selfie">
          <ProfileImage src={item.selfieUrl} alt={t('Selfie of {name}', { name })} initial={name} />
          <figcaption>{t('Selfie')}</figcaption>
        </figure>
        {item.photos.map((photo, index) => (
          <figure key={photo.id ?? index}>
            <ProfileImage src={photo.imageUrl} alt={t('Profile photo {index} of {name}', { index: index + 1, name })} initial={name} />
            <figcaption>{t('Photo {index}', { index: index + 1 })}</figcaption>
          </figure>
        ))}
      </div>
      {item.photos.length === 0 &&  <Alert tone="info">{t('There is no approved photo left to compare with.')}</Alert>}
      {isModerator && (
        <div className="verification-row__actions">
          <Button onClick={() => approve.mutate()} loading={approve.isPending}>
            {t('Same person, verify')}
          </Button>
          <Button variant="secondary" onClick={() => setRejecting(true)} disabled={approve.isPending}>
            {t('Reject')}
          </Button>
        </div>
      )}
      {approve.isError && <Alert tone="error">{toUserMessage(approve.error, t("We couldn't verify this profile."))}</Alert>}
      <ConfirmDialog
        open={rejecting}
        title={t('Reject {name}’s selfie?', { name })}
        confirmLabel={t('Reject')}
        destructive
        busy={reject.isPending}
        confirmDisabled={reason === null}
        error={reject.isError ? toUserMessage(reject.error, t("We couldn't reject the selfie.")) : null}
        onConfirm={() => reject.mutate()}
        onCancel={() => {
          if (!reject.isPending) {
            setRejecting(false);
            setReason(null);
            reject.reset();
          }
        }}
      >
        <p>{t('The selfie is deleted. The person is told the reason and can try again.')}</p>
        <ReasonPicker legend={t('Why is it rejected?')} choices={VERIFICATION_REASONS} value={reason} onChange={setReason} />
      </ConfirmDialog>
    </li>
  );
}

export function VerificationsPage() {
  usePageTitle(t('Profile verifications'));
  const { isModerator } = useStaffArea();
  const queue = useInfiniteQuery({
    queryKey: ['moderation', 'verifications'],
    queryFn: ({ pageParam, signal }) => listVerifications({ page: pageParam, size: 10 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = queue.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">{t('Profile verifications')}</h1>
      <p className="form-note">
        {t('Compare the selfie with the profile photos and check the pose. Selfies are visible to staff only and deleted with the decision.')}
        {!isModerator && ` ${t('A moderator decides.')}`}
      </p>
      {queue.isPending ? (
        <LoadingState label={t('Loading')} />
      ) : queue.isError ? (
        <ErrorState error={queue.error} onRetry={() => void queue.refetch()} fallback={t("We couldn't load the selfies.")} />
      ) : items.length === 0 ? (
        <EmptyState title={t('Nobody is waiting')} />
      ) : (
        <>
          <ul className="verification-rows">
            {items.map((item) => (
              <VerificationRow key={item.id} item={item} />
            ))}
          </ul>
          <LoadMore hasMore={queue.hasNextPage} loading={queue.isFetchingNextPage} onClick={() => void queue.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
