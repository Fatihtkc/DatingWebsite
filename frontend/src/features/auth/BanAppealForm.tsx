import { useState, type FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { TextAreaField } from '@/components/common/TextAreaField';
import { t } from '@/i18n';
import { appealBan } from './authApi';

const MAX = 1000;

/** Shown after a login that was refused because of a ban. It sends the same email and password again. */
export function BanAppealForm({ email, password }: { email: string; password: string }) {
  const [message, setMessage] = useState('');
  const send = useMutation({ mutationFn: () => appealBan(email, password, message.trim()) });

  if (send.isSuccess) {
    return  <Alert tone="success">{t('Thank you. Somebody from our team will look at your account again and email you the decision.')}</Alert>;
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (message.trim() !== '') send.mutate();
  }

  return (
    <form className="auth-card" aria-labelledby="appeal-heading" onSubmit={onSubmit}>
      <h2 id="appeal-heading" className="profile__heading">
        {t('Is this a mistake?')}
      </h2>
      <p className="form-note">{t('Tell us why, and we will look at your account again. You can do this once per suspension.')}</p>
      <TextAreaField
        label={t('Your message')}
        rows={5}
        maxLength={MAX}
        hint={t('{count} of {max} characters', { count: message.length, max: MAX })}
        value={message}
        onChange={(event) => setMessage(event.target.value)}
      />
      {send.isError && <Alert tone="error">{toUserMessage(send.error, t("We couldn't send your message. Please try again."))}</Alert>}
      <Button type="submit" variant="secondary" loading={send.isPending} disabled={message.trim() === ''}>
        {t('Send the appeal')}
      </Button>
    </form>
  );
}
