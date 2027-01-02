import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { useAuth } from '@/features/auth/useAuth';
import { setLoginNotice } from '@/features/auth/loginNotice';
import { PASSWORD_HINT, passwordChangeSchema, type PasswordChangeValues } from '@/features/auth/schemas';
import { changeMyStaffPassword } from '@/features/staff/staffApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';

type FormValues = PasswordChangeValues;

export function StaffPasswordPage({ backTo }: { backTo: string }) {
  usePageTitle(t('Change password'));
  const { signOut } = useAuth();

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(passwordChangeSchema), defaultValues: { oldPassword: '', newPassword: '', confirmPassword: '' } });

  const change = useMutation({
    mutationFn: (values: FormValues) => changeMyStaffPassword({ oldPassword: values.oldPassword, newPassword: values.newPassword }),
    // The change ends every session of the account, this one included (Phase 5): sign out and say why.
    onSuccess: () => {
      reset();
      setLoginNotice('password-changed');
      void signOut();
    },
  });

  const fieldErrors: Readonly<Record<string, string>> = change.error instanceof ApiError ? change.error.fieldErrors : {};
  // InvalidPasswordException ("Old password is incorrect.") arrives as 400 INVALID_PASSWORD.
  const wrongOld = change.error instanceof ApiError && change.error.code === 'INVALID_PASSWORD';

  return (
    <div className="container auth-page">
      <h1 className="auth-page__title">{t('Change password')}</h1>
      <form className="auth-card" noValidate onSubmit={handleSubmit((values) => change.mutate(values))}>
        {change.isSuccess &&  <Alert tone="success">{t('Your password was changed.')}</Alert>}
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
      <Link to={backTo} className="btn btn--ghost">
        {t('Back to my profile')}
      </Link>
    </div>
  );
}
