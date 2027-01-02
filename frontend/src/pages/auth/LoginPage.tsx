import { useEffect, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router';
import { ApiError } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import * as authApi from '@/features/auth/authApi';
import type { LoginChallenge } from '@/features/auth/authApi';
import { BanAppealForm } from '@/features/auth/BanAppealForm';
import { LoginSteps } from '@/features/auth/LoginSteps';
import { loginErrorMessage } from '@/features/auth/loginErrors';
import { clearLoginNotice, readLoginNotice } from '@/features/auth/loginNotice';
import { loginSchema, type LoginValues } from '@/features/auth/schemas';
import { useAuth } from '@/features/auth/useAuth';
import { usePageTitle } from '@/hooks/usePageTitle';
import { rich, t } from '@/i18n';
import { ROUTES } from '@/routes';

export function LoginPage() {
  usePageTitle(t('Log in'));
  const { state, signIn } = useAuth();

  // Shown once, after a flow that signed the person out on purpose (staff password change).
  const [notice] = useState(readLoginNotice);
  useEffect(() => clearLoginNotice(), []);

  const [challenge, setChallenge] = useState<LoginChallenge | null>(null);
  const [stepExpired, setStepExpired] = useState(false);

  // On success signIn() flips the auth state and <PublicOnly> performs the redirect (to the page the
  // person came from if it is theirs to open, otherwise their role's home).
  const mutation = useMutation({
    mutationFn: (values: LoginValues) => authApi.login(values.email, values.password),
    onSuccess: (answer) => {
      if (answer.challenge) setChallenge(answer.challenge);
      else signIn(answer.result);
    },
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<LoginValues>({ resolver: zodResolver(loginSchema), defaultValues: { email: '', password: '' } });

  const fieldErrors: Readonly<Record<string, string>> = mutation.error instanceof ApiError ? mutation.error.fieldErrors : {};
  const hasFieldErrors = Object.keys(fieldErrors).length > 0;
  const expired = state.status === 'anonymous' && state.expired;

  if (challenge) {
    return (
      <div className="container auth-page">
        <h1 className="auth-page__title">{challenge.step === 'TOTP_SETUP' ? t('Set up two-step verification') : t('One more step')}</h1>
        <LoginSteps
          challenge={challenge}
          onSignedIn={signIn}
          onRestart={(tooLate) => {
            setStepExpired(tooLate);
            setChallenge(null);
            reset();
            mutation.reset();
          }}
        />
      </div>
    );
  }

  return (
    <div className="container auth-page">
      <h1 className="auth-page__title">{t('Log in')}</h1>
      <p className="auth-page__lead">{t('Welcome back. Use the email address and password you signed up with.')}</p>

      <form className="auth-card" noValidate onSubmit={handleSubmit((values) => mutation.mutate(values))}>
        {notice === 'password-changed' && !mutation.isError && (
          <Alert tone="success">{t('Your password was changed and you were signed out everywhere. Log in with your new password.')}</Alert>
        )}
        {expired && !notice && !mutation.isError &&  <Alert tone="info">{t('Your session has ended. Log in again to continue.')}</Alert>}
        {stepExpired && !mutation.isError &&  <Alert tone="info">{t('That login expired. Enter your password again.')}</Alert>}
        {mutation.isError && !hasFieldErrors && <Alert tone="error">{loginErrorMessage(mutation.error)}</Alert>}
        <FormField
          label={t('Email address')}
          type="email"
          autoComplete="email"
          inputMode="email"
          error={errors.email?.message ?? fieldErrors.email}
          {...register('email')}
        />
        <FormField
          label={t('Password')}
          type="password"
          autoComplete="current-password"
          error={errors.password?.message ?? fieldErrors.password}
          {...register('password')}
        />
        <Button type="submit" loading={mutation.isPending}>
          {t('Log in')}
        </Button>
        <Link to={ROUTES.forgotPassword}>{t('Forgot your password?')}</Link>
      </form>

      {mutation.error instanceof ApiError && mutation.error.code === 'ACCOUNT_BANNED' && mutation.variables && (
        <BanAppealForm email={mutation.variables.email} password={mutation.variables.password} />
      )}

      <p className="auth-page__footnote">{rich('New to SoulM? {link}', { link: <Link to={ROUTES.signup}>{t('Create your profile')}</Link> })}</p>
    </div>
  );
}
