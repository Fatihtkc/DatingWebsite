import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { PersonCard } from '@/components/dating/PersonCard';
import { useAuth } from '@/features/auth/useAuth';
import { listMyLikes, removeLike } from '@/features/likes/likesApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { locale, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { UserLike } from '@/types/social';
import { displayName, nextPageParam } from '@/utils/format';

export function LikesPage() {
  usePageTitle(t('Likes'));
  const { state } = useAuth();
  const myId = state.status === 'authenticated' ? state.session.userId : null;
  const queryClient = useQueryClient();
  const [target, setTarget] = useState<UserLike | null>(null);

  // myId only keeps one account's cache apart from another's; the request itself carries no id.
  const likes = useInfiniteQuery({
    queryKey: ['likes', myId],
    queryFn: ({ pageParam, signal }) => listMyLikes({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
    enabled: myId !== null,
  });

  const remove = useMutation({
    mutationFn: (like: UserLike) => removeLike(like.id),
    onSuccess: () => {
      setTarget(null);
      // Phase 9: taking back a like also ends a match with that person.
      for (const key of ['likes', 'matches']) void queryClient.invalidateQueries({ queryKey: [key] });
    },
  });

  const items = likes.data?.pages.flatMap((page) => page.content) ?? [];

  function close() {
    if (!remove.isPending) {
      setTarget(null);
      remove.reset();
    }
  }

  return (
    <div className="container page page--narrow">
      <h1 className="page__title">{t('People you liked')}</h1>

      {likes.isPending ? (
        <ListSkeleton label={t('Loading your likes')} />
      ) : likes.isError ? (
        <ErrorState error={likes.error} onRetry={() => void likes.refetch()} fallback={t("We couldn't load your likes.")} />
      ) : items.length === 0 ? (
        <EmptyState
          title={t("You haven't liked anyone yet")}
          action={
            <Link to={APP_ROUTES.discover} className="btn btn--primary">
              {t('Go to Discover')}
            </Link>
          }
        >
          {t('People you like show up here. If they like you back, you will find them under Matches.')}
        </EmptyState>
      ) : (
        <>
          <ul className="people">
            {items.map((like) => (
              <PersonCard
                key={like.id}
                profile={like.likedUser}
                detail={t('Liked on {date}', { date: new Date(like.likedAt).toLocaleDateString(locale()) })}
                actions={
                  <Button variant="secondary" onClick={() => setTarget(like)}>
                    {t('Remove like')}
                  </Button>
                }
              />
            ))}
          </ul>
          <LoadMore hasMore={likes.hasNextPage} loading={likes.isFetchingNextPage} onClick={() => void likes.fetchNextPage()} />
        </>
      )}

      <ConfirmDialog
        open={target !== null}
        title={t('Remove this like?')}
        confirmLabel={t('Remove like')}
        destructive
        busy={remove.isPending}
        error={remove.isError ? toUserMessage(remove.error, t("We couldn't remove the like.")) : null}
        onConfirm={() => target && remove.mutate(target)}
        onCancel={close}
      >
        {target && (
          <p>
            {t('{name} won’t be told. If you are already matched, this also ends the match.', { name: displayName(target.likedUser) })}
          </p>
        )}
      </ConfirmDialog>
    </div>
  );
}
