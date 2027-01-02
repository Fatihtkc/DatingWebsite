import { useInfiniteQuery } from '@tanstack/react-query';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { listStaffActions, type StaffAction } from '@/features/staff/reportsApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { formatDateTime, nextPageParam } from '@/utils/format';

const ACTIONS: Record<StaffAction['action'], string> = {
  HIRED: 'Hired',
  UPDATED: 'Details changed',
  EMAIL_CHANGED: 'Login email changed',
  REMOVED: 'Removed',
  TWO_FACTOR_RESET: 'Two-step verification reset',
};

const KIND = { USER: 'member', MODERATOR: 'moderator', MANAGER: 'manager' } as const;

/** V20: what managers did to staff accounts, and whose two-step verification they reset. */
export function StaffActionsPage() {
  usePageTitle('Staff history');
  const actions = useInfiniteQuery({
    queryKey: ['staff', 'actions'],
    queryFn: ({ pageParam, signal }) => listStaffActions({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = actions.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">Staff history</h1>
      <p className="form-note">Who hired, changed or removed a staff account, newest first. Entries stay when an account is removed.</p>
      {actions.isPending ? (
        <ListSkeleton label="Loading" />
      ) : actions.isError ? (
        <ErrorState error={actions.error} onRetry={() => void actions.refetch()} fallback="We couldn't load the history." />
      ) : items.length === 0 ? (
        <EmptyState title="Nothing recorded yet" />
      ) : (
        <>
          <ul className="complaints">
            {items.map((item) => (
              <li key={item.id} className="complaint-row">
                <div>
                  <strong>{ACTIONS[item.action]}</strong>: {item.targetName ? `${item.targetName} ` : ''}({KIND[item.targetType]} #{item.targetId})
                  <p className="complaint-row__reason">
                    By {item.actorId === null ? 'the server' : `${item.actorName ?? 'a manager'} (#${item.actorId})`} &middot; {formatDateTime(item.doneAt)}
                  </p>
                </div>
              </li>
            ))}
          </ul>
          <LoadMore hasMore={actions.hasNextPage} loading={actions.isFetchingNextPage} onClick={() => void actions.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
