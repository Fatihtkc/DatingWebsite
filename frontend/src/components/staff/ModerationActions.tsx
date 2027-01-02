import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { approveUser, banUser } from '@/features/moderation/moderationApi';
import { BAN_REASONS } from '@/features/moderation/reasons';
import type { UserAdmin } from '@/types/account';
import type { BanReason } from '@/types/enums';
import { ReasonPicker } from './ReasonPicker';

type Kind = 'approve' | 'ban';

interface ModerationActionsProps {
  user: Pick<UserAdmin, 'id' | 'approved' | 'banned'>;
  name: string;
  onUpdated?: (user: UserAdmin) => void;
}

/** Approve and ban, each behind a confirmation. Approving also lifts a ban (the backend's rule). A ban needs a reason. */
export function ModerationActions({ user, name, onUpdated }: ModerationActionsProps) {
  const queryClient = useQueryClient();
  const [reason, setReason] = useState<BanReason | null>(null);
  const [dialog, setDialog] = useState<Kind | null>(null);

  const act = useMutation({
    mutationFn: (kind: Kind) => (kind === 'approve' ? approveUser(user.id) : banUser(user.id, reason!)),
    onSuccess: (updated) => {
      setDialog(null);
      setReason(null);
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
      void queryClient.invalidateQueries({ queryKey: ['staff', 'users'] });
      onUpdated?.(updated);
    },
  });

  function close() {
    if (!act.isPending) {
      setDialog(null);
      setReason(null);
      act.reset();
    }
  }

  const needsApproval = !user.approved;
  const showBan = !user.banned;

  return (
    <>
      {(needsApproval || user.banned) && <Button onClick={() => setDialog('approve')}>{user.banned ? 'Lift ban' : 'Approve'}</Button>}
      {showBan && (
        <Button variant="secondary" onClick={() => setDialog('ban')}>
          Ban
        </Button>
      )}

      <ConfirmDialog
        open={dialog === 'approve'}
        title={user.banned ? `Lift the ban on ${name}?` : `Approve ${name}?`}
        confirmLabel={user.banned ? 'Lift ban' : 'Approve'}
        busy={act.isPending}
        error={act.isError ? toUserMessage(act.error, "We couldn't complete that. Please try again.") : null}
        onConfirm={() => act.mutate('approve')}
        onCancel={close}
      >
        <p>
          {name} will appear in other people&rsquo;s results. Approving always also clears any ban on the account, so they can log in again.
        </p>
      </ConfirmDialog>
      <ConfirmDialog
        open={dialog === 'ban'}
        title={`Ban ${name}?`}
        confirmLabel="Ban"
        destructive
        confirmDisabled={reason === null}
        busy={act.isPending}
        error={act.isError ? toUserMessage(act.error, "We couldn't complete that. Please try again.") : null}
        onConfirm={() => act.mutate('ban')}
        onCancel={close}
      >
        <p>
          {name} will be signed out and won&rsquo;t be able to log in or be seen by others. They see the reason when they try to log in. The ban can be lifted
          later.
        </p>
        <ReasonPicker legend="Why?" choices={BAN_REASONS} value={reason} onChange={setReason} />
      </ConfirmDialog>
    </>
  );
}
