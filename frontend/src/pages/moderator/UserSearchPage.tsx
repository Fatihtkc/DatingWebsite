import { useState, type FormEvent } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { Button } from '@/components/common/Button';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { ModerationActions } from '@/components/staff/ModerationActions';
import { UserReviewCard } from '@/components/staff/UserReviewCard';
import { t } from '@/i18n';
import { adminName } from '@/utils/format';
import { searchUsers } from '@/features/moderation/moderationApi';
import type { MemberStatus } from '@/types/enums';
import { cx } from '@/utils/cx';
import { usePageTitle } from '@/hooks/usePageTitle';
import { nextPageParam } from '@/utils/format';

const STATUSES: readonly { value: MemberStatus | null; label: string }[] = [
  { value: null, label: t('Everyone') },
  { value: 'PENDING', label: t('Awaiting approval') },
  { value: 'APPROVED', label: t('Approved') },
  { value: 'BANNED', label: t('Banned') },
];

export function UserSearchPage() {
  usePageTitle(t('Find people'));
  const [text, setText] = useState('');
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState<MemberStatus | null>(null);

  const results = useInfiniteQuery({
    queryKey: ['moderation', 'search', query, status],
    queryFn: ({ pageParam, signal }) => searchUsers(query, status, { page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = results.data?.pages.flatMap((page) => page.content) ?? [];

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    setQuery(text.trim());
  }

  return (
    <div className="container page">
      <h1 className="page__title">{t('Find people')}</h1>
      <form className="search-bar" role="search" onSubmit={onSubmit}>
        <label className="visually-hidden" htmlFor="user-search">
          {t('Search by first or last name')}
        </label>
        <input id="user-search" type="search" placeholder={t('First or last name')} value={text} onChange={(event) => setText(event.target.value)} />
        <Button type="submit">{t('Search')}</Button>
      </form>

      <div className="segmented" role="group" aria-label={t('Show people')}>
        {STATUSES.map((option) => (
          <button
            key={option.label}
            type="button"
            className={cx('segmented__option', status === option.value && 'is-active')}
            aria-pressed={status === option.value}
            onClick={() => setStatus(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>

      {results.isPending ? (
        <ListSkeleton label={t('Searching')} />
      ) : results.isError ? (
        <ErrorState error={results.error} onRetry={() => void results.refetch()} fallback={t("We couldn't search right now.")} />
      ) : items.length === 0 ? (
        <EmptyState title={t('No one found')}>{query ? t('Nobody here matches "{query}".', { query }) : t('There is nobody in this list.')}</EmptyState>
      ) : (
        <>
          <ul className="people">
            {items.map((user) => (
              <UserReviewCard key={user.id} user={user} actions={<ModerationActions user={user} name={adminName(user)} />} />
            ))}
          </ul>
          <LoadMore hasMore={results.hasNextPage} loading={results.isFetchingNextPage} onClick={() => void results.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
