import { useInfiniteQuery } from '@tanstack/react-query';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { listStaffActions, type StaffAction } from '@/features/staff/reportsApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { formatDateTime, nextPageParam } from '@/utils/format';

const ACTIONS: Record<StaffAction['action'], string> = {
  HIRED: t('Hired'),
  UPDATED: t('Details changed'),
  EMAIL_CHANGED: t('Login email changed'),
  REMOVED: t('Removed'),
  TWO_FACTOR_RESET: t('Two-step verification reset'),
};

const KIND = { USER: t('member'), MODERATOR: t('moderator'), MANAGER: t('manager') };

/** V20: what managers did to staff accounts, and whose two-step verification they reset. */
export function StaffActionsPage() {
  usePageTitle(t('Staff history'));
  const actions = useInfiniteQuery({
    queryKey: ['staff', 'actions'],
    queryFn: ({ pageParam, signal }) => listStaffActions({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = actions.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">{t('Staff history')}</h1>
      <p className="form-note">{t('Who hired, changed or removed a staff account, newest first. Entries stay when an account is removed.')}</p>
      {actions.isPending ? (
        <ListSkeleton label={t('Loading')} />
      ) : actions.isError ? (
        <ErrorState error={actions.error} onRetry={() => void actions.refetch()} fallback={t("We couldn't load the history.")} />
      ) : items.length === 0 ? (
        <EmptyState title={t('Nothing recorded yet')} />
      ) : (
        <>
          <ul className="complaints">
            {items.map((item) => (
              <li key={item.id} className="complaint-row">
                <div>
                  <strong>{ACTIONS[item.action]}</strong>: {item.targetName ? `${item.targetName} ` : ''}({KIND[item.targetType]} #{item.targetId})
                  <p className="complaint-row__reason">
                    {item.actorId === null ? t('By the server') : t('By {name}', { name: `${item.actorName ?? ''} (#${item.actorId})`.trim() })} &middot; {formatDateTime(item.doneAt)}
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
