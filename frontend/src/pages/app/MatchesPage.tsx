import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { PersonCard } from '@/components/dating/PersonCard';
import { deleteMatch } from '@/features/matches/matchesApi';
import { useMatchesQuery } from '@/features/matches/useMatchesQuery';
import { usePageTitle } from '@/hooks/usePageTitle';
import { locale, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { Match } from '@/types/social';
import { displayName } from '@/utils/format';

export function MatchesPage() {
  usePageTitle(t('Matches'));
  const queryClient = useQueryClient();
  const matches = useMatchesQuery();
  const [target, setTarget] = useState<Match | null>(null);

  const unmatch = useMutation({
    mutationFn: (match: Match) => deleteMatch(match.id),
    onSuccess: () => {
      setTarget(null);
      // Phase 9: an unmatch also removes both likes; the conversation stays read-only.
      for (const key of ['matches', 'likes', 'discover']) void queryClient.invalidateQueries({ queryKey: [key] });
    },
  });

  const items = matches.data?.pages.flatMap((page) => page.content) ?? [];

  function close() {
    if (!unmatch.isPending) {
      setTarget(null);
      unmatch.reset();
    }
  }

  return (
    <div className="container page page--narrow">
      <h1 className="page__title">{t('Your matches')}</h1>

      {matches.isPending ? (
        <ListSkeleton label={t('Loading your matches')} />
      ) : matches.isError ? (
        <ErrorState error={matches.error} onRetry={() => void matches.refetch()} fallback={t("We couldn't load your matches.")} />
      ) : items.length === 0 ? (
        <EmptyState
          title={t('No matches yet')}
          action={
            <Link to={APP_ROUTES.discover} className="btn btn--primary">
              {t('Go to Discover')}
            </Link>
          }
        >
          {t('When you like someone and they like you back, they will appear here.')}
        </EmptyState>
      ) : (
        <>
          <ul className="people">
            {items.map((match) => (
              <PersonCard
                key={match.id}
                profile={match.user}
                detail={t('Matched on {date}', { date: new Date(match.matchedAt).toLocaleDateString(locale()) })}
                actions={
                  <>
                    <Link to={APP_ROUTES.conversation(match.user.id)} className="btn btn--primary">
                      {t('Message')}
                    </Link>
                    <Button variant="ghost" onClick={() => setTarget(match)}>
                      {t('Unmatch')}
                    </Button>
                  </>
                }
              />
            ))}
          </ul>
          <LoadMore hasMore={matches.hasNextPage} loading={matches.isFetchingNextPage} onClick={() => void matches.fetchNextPage()} />
        </>
      )}

      <ConfirmDialog
        open={target !== null}
        title={t('Unmatch?')}
        confirmLabel={t('Unmatch')}
        destructive
        busy={unmatch.isPending}
        error={unmatch.isError ? toUserMessage(unmatch.error, t("We couldn't unmatch. Please try again.")) : null}
        onConfirm={() => target && unmatch.mutate(target)}
        onCancel={close}
      >
        {target && (
          <p>
            {t('You and {name} will no longer be able to message each other. Your earlier messages are not deleted.', { name: displayName(target.user) })}
          </p>
        )}
      </ConfirmDialog>
    </div>
  );
}
