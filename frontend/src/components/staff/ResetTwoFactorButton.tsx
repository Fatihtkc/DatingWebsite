import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { resetTwoFactor } from '@/features/auth/twoFactorApi';
import { t } from '@/i18n';
import { Role } from '@/types/enums';

/** Managers only: lets somebody in again who lost both the phone and the recovery codes. */
export function ResetTwoFactorButton({ accountType, id, name }: { accountType: Role; id: number; name: string }) {
  const [open, setOpen] = useState(false);
  const reset = useMutation({ mutationFn: () => resetTwoFactor(accountType, id), onSuccess: () => setOpen(false) });

  return (
    <>
      <Button variant="ghost" onClick={() => setOpen(true)}>
        {t('Reset two-step verification')}
      </Button>
      <ConfirmDialog
        open={open}
        title={t('Reset two-step verification for {name}?', { name })}
        confirmLabel={t('Reset')}
        destructive
        busy={reset.isPending}
        error={reset.isError ? toUserMessage(reset.error, t("We couldn't reset it. Please try again.")) : null}
        onConfirm={() => reset.mutate()}
        onCancel={() => {
          if (!reset.isPending) {
            setOpen(false);
            reset.reset();
          }
        }}
      >
        <p>
          {accountType === Role.USER
            ? t('Do this only when you are sure who is asking. {name} will be signed out everywhere, and can log in with the password alone.', { name })
            : t('Do this only when you are sure who is asking. {name} will be signed out everywhere, and has to set it up again at the next login.', { name })}
        </p>
      </ConfirmDialog>
    </>
  );
}
