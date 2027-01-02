import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { decideAppeal, listAppeals, type BanAppeal } from '@/features/moderation/moderationApi';
import { BAN_REASONS, reasonLabel } from '@/features/moderation/reasons';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { formatDateTime, nextPageParam } from '@/utils/format';

const TEXT = {
  accept: { title: t('Lift this ban?'), label: t('Lift the ban'), body: t('The person can log in again at once and is told by email.') },
  reject: { title: t('Keep this ban?'), label: t('Keep the ban'), body: t('The person is told by email that the suspension stays. They cannot appeal it again.') },
} as const;

function AppealRow({ appeal }: { appeal: BanAppeal }) {
  const { routes } = useStaffArea();
  const queryClient = useQueryClient();
  const [decision, setDecision] = useState<keyof typeof TEXT | null>(null);
  const decide = useMutation({
    mutationFn: (choice: keyof typeof TEXT) => decideAppeal(appeal.id, choice),
    onSuccess: () => {
      setDecision(null);
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
    },
  });
  const name = appeal.user.firstName || appeal.user.username || t('Member {id}', { id: appeal.user.id });
  const text = TEXT[decision ?? 'accept'];

  return (
    <li className="complaint-row">
      <div className="appeal">
        <h2 className="person__name">
          <Link to={routes.user(appeal.user.id)}>{name}</Link>
        </h2>
        <p className="person__meta">
          {[
            t('Banned'),
            reasonLabel(BAN_REASONS, appeal.reason),
            appeal.bannedBy && t('By {name}', { name: appeal.bannedBy.name ?? `#${appeal.bannedBy.id}` }),
            formatDateTime(appeal.bannedAt),
          ]
            .filter(Boolean)
            .join(' · ')}
        </p>
        <p className="complaint-reason">{appeal.message}</p>
        <p className="person__meta">{t('Sent {date}', { date: formatDateTime(appeal.createdAt) })}</p>
      </div>
      <div className="verification-row__actions">
        <Button onClick={() => setDecision('accept')}>{t('Lift the ban')}</Button>
        <Button variant="secondary" onClick={() => setDecision('reject')}>
          {t('Keep the ban')}
        </Button>
      </div>
      <ConfirmDialog
        open={decision !== null}
        title={text.title}
        confirmLabel={text.label}
        busy={decide.isPending}
        error={decide.isError ? toUserMessage(decide.error, t("We couldn't save the decision.")) : null}
        onConfirm={() => decision && decide.mutate(decision)}
        onCancel={() => {
          if (!decide.isPending) {
            setDecision(null);
            decide.reset();
          }
        }}
      >
        <p>{text.body}</p>
      </ConfirmDialog>
    </li>
  );
}

/** V21: banned members who ask for another look. Whoever made a ban cannot be the one who turns its appeal down. */
export function AppealsPage() {
  usePageTitle(t('Ban appeals'));
  const appeals = useInfiniteQuery({
    queryKey: ['moderation', 'appeals'],
    queryFn: ({ pageParam, signal }) => listAppeals({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = appeals.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">{t('Ban appeals')}</h1>
      <p className="form-note">{t('Oldest first. Open the profile to see the earlier decisions. A moderator cannot keep a ban they made themselves; somebody else decides then.')}</p>
      {appeals.isPending ? (
        <ListSkeleton label={t('Loading')} />
      ) : appeals.isError ? (
        <ErrorState error={appeals.error} onRetry={() => void appeals.refetch()} fallback={t("We couldn't load the appeals.")} />
      ) : items.length === 0 ? (
        <EmptyState title={t('No open appeals')} />
      ) : (
        <>
          <ul className="complaints">
            {items.map((appeal) => (
              <AppealRow key={appeal.id} appeal={appeal} />
            ))}
          </ul>
          <LoadMore hasMore={appeals.hasNextPage} loading={appeals.isFetchingNextPage} onClick={() => void appeals.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
