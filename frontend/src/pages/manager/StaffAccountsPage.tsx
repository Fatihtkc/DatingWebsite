import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { ResetTwoFactorButton } from '@/components/staff/ResetTwoFactorButton';
import { useAuth } from '@/features/auth/useAuth';
import { StaffAccountDialog } from '@/features/staff/StaffAccountDialog';
import { fireStaff, listStaff, type StaffKind } from '@/features/staff/staffApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import type { StaffProfile } from '@/types/account';
import { Role } from '@/types/enums';
import { formatDate, fullName, nextPageParam } from '@/utils/format';

const TEXT = {
  moderator: { title: t('Moderators'), hire: t('Hire a moderator'), remove: t('Remove this moderator?'), empty: t('No moderators yet.') },
  manager: { title: t('Managers'), hire: t('Hire a manager'), remove: t('Remove this manager?'), empty: t('No managers yet.') },
} satisfies Record<StaffKind, object>;

/**
 * Lists, hires, edits and fires moderators or managers (every /api/admin/{moderators|managers} endpoint is MANAGER
 * only). A manager cannot fire themselves: the button is not offered, and the server would answer 403 anyway.
 */
export function StaffAccountsPage({ kind }: { kind: StaffKind }) {
  const text = TEXT[kind];
  usePageTitle(text.title);
  const { state } = useAuth();
  const myId = state.status === 'authenticated' ? state.session.userId : null;
  const queryClient = useQueryClient();

  const [editing, setEditing] = useState<StaffProfile | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [firing, setFiring] = useState<StaffProfile | null>(null);

  const accounts = useInfiniteQuery({
    queryKey: ['staff', kind],
    queryFn: ({ pageParam, signal }) => listStaff(kind, { page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });

  const fire = useMutation({
    mutationFn: (account: StaffProfile) => fireStaff(kind, account.id),
    onSuccess: () => {
      setFiring(null);
      void queryClient.invalidateQueries({ queryKey: ['staff'] });
    },
  });

  const items = accounts.data?.pages.flatMap((page) => page.content) ?? [];
  const isMe = (account: StaffProfile) => kind === 'manager' && account.id === myId;

  function openDialog(account: StaffProfile | null) {
    setEditing(account);
    setDialogOpen(true);
  }

  function closeFire() {
    if (!fire.isPending) {
      setFiring(null);
      fire.reset();
    }
  }

  return (
    <div className="container page">
      <div className="page__header">
        <h1 className="page__title">{text.title}</h1>
        <Button onClick={() => openDialog(null)}>{text.hire}</Button>
      </div>

      {accounts.isPending ? (
        <ListSkeleton label={t('Loading')} />
      ) : accounts.isError ? (
        <ErrorState error={accounts.error} onRetry={() => void accounts.refetch()} fallback={t("We couldn't load the accounts.")} />
      ) : items.length === 0 ? (
        <EmptyState title={text.empty} action={<Button onClick={() => openDialog(null)}>{text.hire}</Button>} />
      ) : (
        <>
          <ul className="people">
            {items.map((account) => {
              const name = fullName(account) || account.email || `#${account.id}`;
              return (
                <li key={account.id} className="person">
                  <span className="person__photo">
                    <ProfileImage src={account.imageUrl} alt="" initial={name} />
                  </span>
                  <div className="person__body">
                    <h2 className="person__name">
                      {name}
                      {isMe(account) && <span className="badge"> {t('You')}</span>}
                    </h2>
                    <p className="person__meta">
                      {[account.email, account.phone, account.startDate ? t('since {date}', { date: formatDate(account.startDate) }) : null].filter(Boolean).join(' · ')}
                    </p>
                  </div>
                  <div className="person__actions">
                    <Button variant="secondary" onClick={() => openDialog(account)}>
                      {t('Edit')}
                    </Button>
                    {!isMe(account) && <ResetTwoFactorButton accountType={kind === 'manager' ? Role.MANAGER : Role.MODERATOR} id={account.id} name={name} />}
                    {!isMe(account) && (
                      <Button variant="ghost" onClick={() => setFiring(account)}>
                        {t('Remove')}
                      </Button>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
          <LoadMore hasMore={accounts.hasNextPage} loading={accounts.isFetchingNextPage} onClick={() => void accounts.fetchNextPage()} />
        </>
      )}

      {dialogOpen && (
        <StaffAccountDialog key={editing?.id ?? 'new'} kind={kind} account={editing} open onClose={() => setDialogOpen(false)} />
      )}

      <ConfirmDialog
        open={firing !== null}
        title={text.remove}
        confirmLabel={t('Remove account')}
        destructive
        busy={fire.isPending}
        error={fire.isError ? toUserMessage(fire.error, t("We couldn't remove the account.")) : null}
        onConfirm={() => firing && fire.mutate(firing)}
        onCancel={closeFire}
      >
        <p>
          {t('{name} will be signed out everywhere and the account deleted, together with its photo. This cannot be undone.', {
            name: firing ? fullName(firing) || firing.email : '',
          })}
        </p>
      </ConfirmDialog>
    </div>
  );
}
