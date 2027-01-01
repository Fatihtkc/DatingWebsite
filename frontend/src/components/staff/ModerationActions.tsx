import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { approveUser, banUser } from '@/features/moderation/moderationApi';
import { updateUserAccountFlags } from '@/features/staff/staffApi';
import { useStaffArea } from '@/features/staff/useStaffArea';
import type { UserAdmin } from '@/types/account';

type Kind = 'approve' | 'ban';

type KnownFlags = Pick<UserAdmin, 'id' | 'approved' | 'banned'> & Partial<Pick<UserAdmin, 'confirmed' | 'personalityScore'>>;

interface ModerationActionsProps {
  user: KnownFlags;
  name: string;
  onUpdated?: (user: UserAdmin) => void;
}

function hasAllFlags(user: KnownFlags): user is KnownFlags & Pick<UserAdmin, 'confirmed' | 'personalityScore'> {
  return typeof user.confirmed === 'boolean' && typeof user.personalityScore === 'number';
}

/**
 * Approve and ban, each behind a confirmation. Approving also lifts a ban (the backend's rule), so it is how a
 * ban is lifted. Moderators use the moderation endpoints. Managers are not admitted there (403), so for them the
 * same change goes through PUT /api/admin/users/{id}, which overwrites all four account flags: it is offered only
 * when all four are known (the member was opened from a list).
 */
export function ModerationActions({ user, name, onUpdated }: ModerationActionsProps) {
  const queryClient = useQueryClient();
  const { isModerator } = useStaffArea();
  const [dialog, setDialog] = useState<Kind | null>(null);

  const act = useMutation({
    mutationFn: (kind: Kind) => {
      if (isModerator) return kind === 'approve' ? approveUser(user.id) : banUser(user.id);
      if (!hasAllFlags(user)) throw new Error('The account flags are not known.');
      const flags = { approved: user.approved, banned: user.banned, confirmed: user.confirmed, personalityScore: user.personalityScore };
      return updateUserAccountFlags(user.id, kind === 'approve' ? { ...flags, approved: true, banned: false } : { ...flags, banned: true });
    },
    onSuccess: (updated) => {
      setDialog(null);
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
      void queryClient.invalidateQueries({ queryKey: ['staff', 'users'] });
      onUpdated?.(updated);
    },
  });

  function close() {
    if (!act.isPending) {
      setDialog(null);
      act.reset();
    }
  }

  if (!isModerator && !hasAllFlags(user)) {
    return <Alert tone="info">Open this person from the people search to approve or ban them.</Alert>;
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
        busy={act.isPending}
        error={act.isError ? toUserMessage(act.error, "We couldn't complete that. Please try again.") : null}
        onConfirm={() => act.mutate('ban')}
        onCancel={close}
      >
        <p>
          {name} will be signed out and won&rsquo;t be able to log in or be seen by others. The server does not record a reason. You can lift the ban later by
          approving them.
        </p>
      </ConfirmDialog>
    </>
  );
}
