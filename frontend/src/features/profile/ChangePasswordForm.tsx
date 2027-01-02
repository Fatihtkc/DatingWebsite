import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { PASSWORD_HINT, passwordChangeSchema, type PasswordChangeValues } from '@/features/auth/schemas';
import { useAuth } from '@/features/auth/useAuth';
import { t } from '@/i18n';
import { changeMyPassword } from './profileApi';

/** Member password change. Other devices are signed out; this one continues with the new tokens. */
export function ChangePasswordForm() {
  const { signIn } = useAuth();

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<PasswordChangeValues>({ resolver: zodResolver(passwordChangeSchema), defaultValues: { oldPassword: '', newPassword: '', confirmPassword: '' } });

  const change = useMutation({
    mutationFn: (values: PasswordChangeValues) => changeMyPassword({ oldPassword: values.oldPassword, newPassword: values.newPassword }),
    onSuccess: (result) => {
      reset();
      signIn(result);
    },
  });

  const fieldErrors: Readonly<Record<string, string>> = change.error instanceof ApiError ? change.error.fieldErrors : {};
  const wrongOld = change.error instanceof ApiError && change.error.code === 'INVALID_PASSWORD';

  return (
    <section className="settings-section" aria-labelledby="change-password-title">
      <h2 id="change-password-title" className="profile__heading">{t('Change password')}</h2>
      <form className="panel" noValidate onSubmit={handleSubmit((values) => change.mutate(values))}>
        {change.isSuccess &&  <Alert tone="success">{t('Your password was changed. You were signed out on your other devices.')}</Alert>}
        {change.isError && !wrongOld && Object.keys(fieldErrors).length === 0 && (
          <Alert tone="error">{toUserMessage(change.error, t("We couldn't change your password. Please try again."))}</Alert>
        )}
        <FormField
          label={t('Current password')}
          type="password"
          autoComplete="current-password"
          error={errors.oldPassword?.message ?? (wrongOld ? t('That is not your current password.') : fieldErrors.oldPassword)}
          {...register('oldPassword')}
        />
        <FormField label={t('New password')} type="password" autoComplete="new-password" hint={PASSWORD_HINT} error={errors.newPassword?.message ?? fieldErrors.newPassword} {...register('newPassword')} />
        <FormField label={t('Confirm new password')} type="password" autoComplete="new-password" error={errors.confirmPassword?.message} {...register('confirmPassword')} />
        <Button type="submit" loading={change.isPending}>
          {t('Change password')}
        </Button>
      </form>
    </section>
  );
}
