import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { Modal } from '@/components/common/Modal';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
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
  const titles = { enable: 'Set up two-step verification', disable: 'Turn off two-step verification?', renew: 'Get new recovery codes', codes: 'Two-step verification is on' } as const;

  return (
    <section className="settings-section" aria-labelledby="two-factor-title">
      <h2 id="two-factor-title" className="profile__heading">Two-step verification</h2>
      <div className="panel">
        {status.isPending ? (
          <LoadingState label="Loading" />
        ) : status.isError ? (
          <ErrorState error={status.error} onRetry={() => void status.refetch()} fallback="We couldn't load this setting." />
        ) : status.data.enabled ? (
          <>
            <p>
              <strong>On.</strong> Logging in needs your password and a code from your authenticator app. Recovery codes left: {status.data.recoveryCodesLeft}.
            </p>
            <div className="two-factor-codes__actions">
              <Button variant="secondary" onClick={() => setDialog({ kind: 'renew' })}>
                New recovery codes
              </Button>
              {!status.data.required && (
                <Button variant="ghost" onClick={() => setDialog({ kind: 'disable' })}>
                  Turn off
                </Button>
              )}
            </div>
          </>
        ) : (
          <>
            <p>Off. Add a code from your phone to your password, so nobody gets in with the password alone.</p>
            {begin.isError && <Alert tone="error">{toUserMessage(begin.error, "We couldn't start the set-up. Please try again.")}</Alert>}
            <Button loading={begin.isPending} onClick={() => begin.mutate()}>
              Turn on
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
            {dialog.kind === 'renew' && <p>Your old recovery codes stop working.</p>}
            {dialog.kind === 'disable' && (
              <>
                <p>Your password alone will be enough to log in.</p>
                <FormField
                  label="Your password"
                  type="password"
                  autoComplete="current-password"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  error={wrongPassword ? 'That is not your password.' : undefined}
                />
              </>
            )}
            <CodeForm
              label="Code from your app"
              {...(dialog.kind === 'enable' ? {} : { hint: 'A recovery code works too.' })}
              digitsOnly={dialog.kind === 'enable'}
              submitLabel={dialog.kind === 'disable' ? 'Turn off' : 'Continue'}
              busy={submit.isPending}
              error={wrongPassword ? null : submit.error}
              onSubmit={(code) => submit.mutate(code)}
            />
            <Button variant="ghost" onClick={close} disabled={submit.isPending}>
              Cancel
            </Button>
          </div>
        ) : null}
      </Modal>
    </section>
  );
}
