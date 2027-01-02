import { useEffect, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { LoadingState } from '@/components/common/StateViews';
import { t } from '@/i18n';
import type { NotificationSettings } from '@/types/account';
import { PushNotificationsCard } from '@/features/push/PushNotificationsCard';
import { getNotificationSettings, updateNotificationSettings } from './notificationsApi';

const SWITCHES: ReadonlyArray<{ key: keyof NotificationSettings; title: string; description: string }> = [
  { key: 'matchNotificationsEnabled', title: t('New matches'), description: t('When someone you liked likes you back.') },
  { key: 'messageNotificationsEnabled', title: t('Messages'), description: t('When a match writes to you while you are away.') },
  { key: 'likeNotificationsEnabled', title: t('Likes'), description: t('When someone likes your profile.') },
];

/** Notification preferences (Phase 9). Loads the stored values (or the server defaults) and saves all three at once. */
export function NotificationSettingsForm() {
  const queryClient = useQueryClient();
  const stored = useQuery({ queryKey: ['notifications', 'settings'], queryFn: ({ signal }) => getNotificationSettings(signal) });
  const [values, setValues] = useState<NotificationSettings | null>(null);

  useEffect(() => {
    if (stored.data) setValues(stored.data);
  }, [stored.data]);

  const save = useMutation({
    mutationFn: (next: NotificationSettings) => updateNotificationSettings(next),
    onSuccess: (_data, next) => queryClient.setQueryData(['notifications', 'settings'], next),
  });

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (values) save.mutate(values);
  }

  const dirty = values !== null && stored.data !== undefined && SWITCHES.some(({ key }) => values[key] !== stored.data[key]);

  return (
    <section className="settings-section" aria-labelledby="notification-settings-title">
      <h2 id="notification-settings-title" className="profile__heading">{t('Notifications')}</h2>
      <PushNotificationsCard />
      {stored.isPending ? (
        <LoadingState label={t('Loading your notification settings')} />
      ) : stored.isError || values === null ? (
        <Alert tone="error">{toUserMessage(stored.error, t("We couldn't load your notification settings."))}</Alert>
      ) : (
        <form className="panel" noValidate onSubmit={onSubmit}>
          {save.isSuccess && !dirty &&  <Alert tone="success">{t('Your notification settings were saved.')}</Alert>}
          {save.isError && <Alert tone="error">{toUserMessage(save.error, t("We couldn't save your notification settings."))}</Alert>}
          <fieldset className="switch-list">
            <legend className="visually-hidden">{t('Notify me about')}</legend>
            {SWITCHES.map(({ key, title, description }) => (
              <label key={key} className="switch-row">
                <input
                  type="checkbox"
                  checked={values[key]}
                  onChange={(event) => {
                    save.reset();
                    setValues({ ...values, [key]: event.target.checked });
                  }}
                />
                <span className="switch-row__text">
                  <span className="switch-row__title">{title}</span>
                  <span className="form-note">{description}</span>
                </span>
              </label>
            ))}
          </fieldset>
          <Button type="submit" loading={save.isPending} disabled={!dirty}>
            {t('Save notification settings')}
          </Button>
        </form>
      )}
    </section>
  );
}
