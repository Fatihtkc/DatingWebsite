import { useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { LoadingState } from '@/components/common/StateViews';
import { t } from '@/i18n';
import { beginLoginSetup, verifyLogin, type LoginChallenge } from './authApi';
import { CodeForm, RecoveryCodes, SetupKey } from './TwoFactorParts';
import type { AuthResult } from './types';

interface LoginStepsProps {
  challenge: LoginChallenge;
  onSignedIn: (result: AuthResult) => void;
  /** Back to the password form: the person gave up, or the login expired. */
  onRestart: (expired: boolean) => void;
}

const isExpired = (error: unknown) => error instanceof ApiError && error.code === 'LOGIN_EXPIRED';

/** What a login still owes after the right password: a code, or setting up two-step verification (staff). */
export function LoginSteps({ challenge: first, onSignedIn, onRestart }: LoginStepsProps) {
  const [challenge, setChallenge] = useState(first);
  const [finished, setFinished] = useState<AuthResult | null>(null);

  const setup = useQuery({
    queryKey: ['login-setup', challenge.challenge],
    // Without the abort signal on purpose: a remount (React's StrictMode does one) would cancel this request and send a
    // second one, and the key stored last on the server need not be the one on the screen.
    queryFn: () => beginLoginSetup(challenge.challenge),
    enabled: challenge.step === 'TOTP_SETUP',
    staleTime: Infinity, // every request makes a new key, and the old one stops working
    gcTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    retry: false,
  });

  const verify = useMutation({
    mutationFn: (code: string) => verifyLogin(challenge.challenge, code),
    onSuccess: (answer) => {
      if (answer.challenge) setChallenge(answer.challenge);
      else if (answer.result.recoveryCodes) setFinished(answer.result); // sign in only after the codes were shown
      else onSignedIn(answer.result);
    },
    onError: (error) => {
      if (isExpired(error)) onRestart(true);
    },
  });

  if (finished?.recoveryCodes) {
    return (
      <div className="auth-card">
        <RecoveryCodes codes={finished.recoveryCodes} onDone={() => onSignedIn(finished)} />
      </div>
    );
  }

  return (
    <div className="auth-card">
      {challenge.step === 'TOTP_SETUP' && (
        <>
          <p>{t('Your account can see other people’s data, so it needs two-step verification: your password and a code from your phone.')}</p>
          {setup.isPending ? (
            <LoadingState label={t('Preparing your key')} />
          ) : setup.isError ? (
            <Alert tone="error">{toUserMessage(setup.error, t("We couldn't prepare the set-up. Please start again."))}</Alert>
          ) : (
            <SetupKey setup={setup.data} />
          )}
        </>
      )}
      {challenge.step === 'EMAIL_CODE' && (
        <p>{t('There were many failed logins for your account, so we sent a code to your email address. It works for 10 minutes.')}</p>
      )}
      {(challenge.step !== 'TOTP_SETUP' || setup.isSuccess) && (
        <CodeForm
          key={challenge.challenge}
          label={challenge.step === 'EMAIL_CODE' ? t('Code from the email') : t('Code from your app')}
          {...(challenge.step === 'TOTP' ? { hint: t('Lost your phone? Enter one of your recovery codes instead.') } : {})}
          digitsOnly={challenge.step !== 'TOTP'}
          submitLabel={t('Continue')}
          busy={verify.isPending}
          error={isExpired(verify.error) ? null : verify.error}
          onSubmit={(code) => verify.mutate(code)}
        />
      )}
      <Button variant="ghost" onClick={() => onRestart(false)}>
        {t('Start again')}
      </Button>
    </div>
  );
}
