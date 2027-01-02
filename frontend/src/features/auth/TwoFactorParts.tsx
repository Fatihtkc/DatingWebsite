import { useId, useMemo, useState, type FormEvent } from 'react';
import qrcode from 'qrcode-generator';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { rich, t } from '@/i18n';
import type { TwoFactorSetup } from './twoFactorApi';

/** The authenticator key as a QR code, with the text for people who read this on the phone itself. */
export function SetupKey({ setup }: { setup: TwoFactorSetup }) {
  const image = useMemo(() => {
    const code = qrcode(0, 'M');
    code.addData(setup.uri);
    code.make();
    return code.createDataURL(5, 20);
  }, [setup.uri]);

  return (
    <div className="two-factor-key">
      <img src={image} alt={t('QR code for your authenticator app')} className="two-factor-key__image" />
      <p>{rich('Scan this with an authenticator app such as Google Authenticator, Microsoft Authenticator or 1Password. Can’t scan it? Type this key: {code}', { code: <code className="two-factor-key__text">{setup.secret.match(/.{1,4}/g)?.join(' ')}</code> })}</p>
    </div>
  );
}

interface CodeFormProps {
  label: string;
  hint?: string;
  submitLabel: string;
  busy: boolean;
  error: Error | null;
  /** Recovery codes have letters; every other code is digits only. */
  digitsOnly?: boolean;
  onSubmit: (code: string) => void;
}

export function CodeForm({ label, hint, submitLabel, busy, error, digitsOnly = false, onSubmit }: CodeFormProps) {
  const [code, setCode] = useState('');
  const wrong = error instanceof ApiError && error.code === 'INVALID_CODE';

  function submit(event: FormEvent) {
    event.preventDefault();
    if (code.trim() !== '' && !busy) onSubmit(code.trim());
  }

  return (
    <form className="two-factor-form" noValidate onSubmit={submit}>
      {error && !wrong && <Alert tone="error">{toUserMessage(error, t("We couldn't check that code. Please try again."))}</Alert>}
      <FormField
        label={label}
        {...(hint ? { hint } : {})}
        autoComplete="one-time-code"
        inputMode={digitsOnly ? 'numeric' : 'text'}
        maxLength={20}
        value={code}
        onChange={(event) => setCode(event.target.value)}
        error={wrong ? t('That code is not right. Wait for the next one and try again.') : undefined}
      />
      <Button type="submit" loading={busy}>
        {submitLabel}
      </Button>
    </form>
  );
}

/** Shown once: the server keeps only their hashes. */
export function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  const titleId = useId();
  const [copied, setCopied] = useState(false);
  const text = codes.join('\n');

  return (
    <section className="two-factor-codes" aria-labelledby={titleId}>
      <h2 id={titleId} className="profile__heading">{t('Save your recovery codes')}</h2>
      <p>{t('Each code lets you in once if you lose your phone. Keep them somewhere safe: they are not shown again.')}</p>
      <ul className="two-factor-codes__list">
        {codes.map((code) => (
          <li key={code}>
            <code>{code}</code>
          </li>
        ))}
      </ul>
      <div className="two-factor-codes__actions">
        <Button
          variant="secondary"
          onClick={() => void navigator.clipboard?.writeText(text).then(() => setCopied(true), () => setCopied(false))}
        >
          {copied ? t('Copied') : t('Copy codes')}
        </Button>
        <a className="btn btn--secondary" download="soulm-recovery-codes.txt" href={`data:text/plain;charset=utf-8,${encodeURIComponent(text)}`}>
          {t('Download')}
        </a>
        <Button onClick={onDone}>{t('I saved them')}</Button>
      </div>
    </section>
  );
}
