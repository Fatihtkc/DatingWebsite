import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { ApiError, toUserMessage } from '@/api/errors';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { FormField } from '@/components/common/FormField';
import { useAuth } from '@/features/auth/useAuth';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';
import { disablePushOnSignOut } from '@/features/push/webPush';
import { deleteMyAccount } from './profileApi';

/**
 * Permanent account deletion (DELETE /api/users/{id}, current password required). On success every session of
 * the account has already ended on the server, so this device signs out locally and leaves the guarded area.
 */
export function DeleteAccountSection() {
  const { state, signOut } = useAuth();
  const navigate = useNavigate();
  const userId = state.status === 'authenticated' ? state.session.userId : null;
  const [open, setOpen] = useState(false);
  const [password, setPassword] = useState('');

  const remove = useMutation({
    mutationFn: () => {
      if (userId === null) throw new Error('Not signed in.');
      return deleteMyAccount(userId, password);
    },
    onSuccess: () => {
      navigate(ROUTES.home, { replace: true }); // leave the guarded area first, so no redirect to /login
      void disablePushOnSignOut().finally(() => void signOut()); // the server already dropped the account's push token

    },
  });

  function close() {
    if (remove.isPending) return;
    setOpen(false);
    setPassword('');
    remove.reset();
  }

  const wrongPassword = remove.error instanceof ApiError && remove.error.code === 'INVALID_PASSWORD';
  const fieldError = remove.error instanceof ApiError ? remove.error.fieldErrors.password : undefined;
  const generalError = remove.isError && !wrongPassword && !fieldError ? toUserMessage(remove.error, t("We couldn't delete your account. Please try again.")) : null;

  return (
    <section className="danger-zone" aria-labelledby="delete-account-title">
      <h2 id="delete-account-title" className="profile__heading">{t('Delete account')}</h2>
      <p className="form-note">
        {t('This permanently removes your profile, photos, likes, matches and every conversation, for you and for the people you talked to. It cannot be undone.')}
      </p>
      <Button className="btn--danger" onClick={() => setOpen(true)} disabled={userId === null}>
        {t('Delete my account')}
      </Button>
      <ConfirmDialog
        open={open}
        title={t('Delete your account?')}
        confirmLabel={t('Delete permanently')}
        destructive
        busy={remove.isPending}
        error={generalError}
        onCancel={close}
        onConfirm={() => {
          if (password !== '') remove.mutate();
        }}
      >
        <p>{t('Your profile, photos, matches and conversations will be deleted and you will be signed out on every device.')}</p>
        <FormField
          label={t('Your password')}
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          error={wrongPassword ? t('That is not your password.') : fieldError}
        />
      </ConfirmDialog>
    </section>
  );
}
