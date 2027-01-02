import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { Modal } from '@/components/common/Modal';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { rich, t } from '@/i18n';
import { beginTwoFactor, disableTwoFactor, enableTwoFactor, getTwoFactorStatus, replaceRecoveryCodes, type TwoFactorSetup } from './twoFactorApi';
import { CodeForm, RecoveryCodes, SetupKey } from './TwoFactorParts';

const KEY = ['two-factor'] as const;

type Dialog = { kind: 'enable'; setup: TwoFactorSetup } | { kind: 'disable' } | { kind: 'renew' } | { kind: 'codes'; codes: string[] };

/** Two-step verification of the signed-in account: members turn it on and off, staff can only renew their recovery codes. */
export function TwoFactorSection() {
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const [password, setPassword] = useState('');
  const status = useQuery({ queryKey: KEY, queryFn: ({ signal }) => getTwoFactorStatus(signal) });
  const refresh = () => void queryClient.invalidateQueries({ queryKey: KEY });

  const begin = useMutation({ mutationFn: beginTwoFactor, onSuccess: (setup) => setDialog({ kind: 'enable', setup }) });
  const submit = useMutation({
    mutationFn: async (code: string): Promise<string[] | null> => {
      if (dialog?.kind === 'enable') return enableTwoFactor(code);
      if (dialog?.kind === 'renew') return replaceRecoveryCodes(code);
      await disableTwoFactor(password, code);
      return null;
    },
    onSuccess: (codes) => {
      refresh();
      setDialog(codes ? { kind: 'codes', codes } : null);
      setPassword('');
    },
  });

  function close() {
    if (submit.isPending) return;
    setDialog(null);
    setPassword('');
    submit.reset();
  }

  const wrongPassword = submit.error instanceof ApiError && submit.error.code === 'INVALID_PASSWORD';
  const titles = { enable: t('Set up two-step verification'), disable: t('Turn off two-step verification?'), renew: t('Get new recovery codes'), codes: t('Two-step verification is on') } as const;

  return (
    <section className="settings-section" aria-labelledby="two-factor-title">
      <h2 id="two-factor-title" className="profile__heading">{t('Two-step verification')}</h2>
      <div className="panel">
        {status.isPending ? (
          <LoadingState label={t('Loading')} />
        ) : status.isError ? (
          <ErrorState error={status.error} onRetry={() => void status.refetch()} fallback={t("We couldn't load this setting.")} />
        ) : status.data.enabled ? (
          <>
            <p>
              {rich('{strong} Logging in needs your password and a code from your authenticator app. Recovery codes left: {recoveryCodesLeft}.', { strong: <strong>{t('On.')}</strong>, recoveryCodesLeft: status.data.recoveryCodesLeft })}
            </p>
            <div className="two-factor-codes__actions">
              <Button variant="secondary" onClick={() => setDialog({ kind: 'renew' })}>
                {t('New recovery codes')}
              </Button>
              {!status.data.required && (
                <Button variant="ghost" onClick={() => setDialog({ kind: 'disable' })}>
                  {t('Turn off')}
                </Button>
              )}
            </div>
          </>
        ) : (
          <>
            <p>{t('Off. Add a code from your phone to your password, so nobody gets in with the password alone.')}</p>
            {begin.isError && <Alert tone="error">{toUserMessage(begin.error, t("We couldn't start the set-up. Please try again."))}</Alert>}
            <Button loading={begin.isPending} onClick={() => begin.mutate()}>
              {t('Turn on')}
            </Button>
          </>
        )}
      </div>

      <Modal open={dialog !== null} title={dialog ? titles[dialog.kind] : ''} onClose={close} locked={submit.isPending || dialog?.kind === 'codes'}>
        {dialog?.kind === 'codes' ? (
          <RecoveryCodes codes={dialog.codes} onDone={close} />
        ) : dialog ? (
          <div className="modal__body">
            {dialog.kind === 'enable' && <SetupKey setup={dialog.setup} />}
            {dialog.kind === 'renew' &&  <p>{t('Your old recovery codes stop working.')}</p>}
            {dialog.kind === 'disable' && (
              <>
                <p>{t('Your password alone will be enough to log in.')}</p>
                <FormField
                  label={t('Your password')}
                  type="password"
                  autoComplete="current-password"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  error={wrongPassword ? t('That is not your password.') : undefined}
                />
              </>
            )}
            <CodeForm
              label={t('Code from your app')}
              {...(dialog.kind === 'enable' ? {} : { hint: t('A recovery code works too.') })}
              digitsOnly={dialog.kind === 'enable'}
              submitLabel={dialog.kind === 'disable' ? t('Turn off') : t('Continue')}
              busy={submit.isPending}
              error={wrongPassword ? null : submit.error}
              onSubmit={(code) => submit.mutate(code)}
            />
            <Button variant="ghost" onClick={close} disabled={submit.isPending}>
              {t('Cancel')}
            </Button>
          </div>
        ) : null}
      </Modal>
    </section>
  );
}
