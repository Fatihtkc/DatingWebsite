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
import { formatDateTime, nextPageParam } from '@/utils/format';

const TEXT = {
  accept: { title: 'Lift this ban?', label: 'Lift the ban', body: 'The person can log in again at once and is told by email.' },
  reject: { title: 'Keep this ban?', label: 'Keep the ban', body: 'The person is told by email that the suspension stays. They cannot appeal it again.' },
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
  const name = appeal.user.firstName || appeal.user.username || `Member ${appeal.user.id}`;
  const text = TEXT[decision ?? 'accept'];

  return (
    <li className="complaint-row">
      <div className="appeal">
        <h2 className="person__name">
          <Link to={routes.user(appeal.user.id)}>{name}</Link>
        </h2>
        <p className="person__meta">
          Banned{appeal.reason && ` for: ${reasonLabel(BAN_REASONS, appeal.reason)}`}
          {appeal.bannedBy && ` · by ${appeal.bannedBy.name ?? `#${appeal.bannedBy.id}`}`}
          {appeal.bannedAt && ` · ${formatDateTime(appeal.bannedAt)}`}
        </p>
        <p className="complaint-reason">{appeal.message}</p>
        <p className="person__meta">Sent {formatDateTime(appeal.createdAt)}</p>
      </div>
      <div className="verification-row__actions">
        <Button onClick={() => setDecision('accept')}>Lift the ban</Button>
        <Button variant="secondary" onClick={() => setDecision('reject')}>
          Keep the ban
        </Button>
      </div>
      <ConfirmDialog
        open={decision !== null}
        title={text.title}
        confirmLabel={text.label}
        busy={decide.isPending}
        error={decide.isError ? toUserMessage(decide.error, "We couldn't save the decision.") : null}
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
  usePageTitle('Ban appeals');
  const appeals = useInfiniteQuery({
    queryKey: ['moderation', 'appeals'],
    queryFn: ({ pageParam, signal }) => listAppeals({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = appeals.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">Ban appeals</h1>
      <p className="form-note">Oldest first. Open the profile to see the earlier decisions. A moderator cannot keep a ban they made themselves; somebody else decides then.</p>
      {appeals.isPending ? (
        <ListSkeleton label="Loading" />
      ) : appeals.isError ? (
        <ErrorState error={appeals.error} onRetry={() => void appeals.refetch()} fallback="We couldn't load the appeals." />
      ) : items.length === 0 ? (
        <EmptyState title="No open appeals" />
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
