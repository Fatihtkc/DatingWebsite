import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { rich, t } from '@/i18n';
import { usePushNotifications } from './usePushNotifications';

/**
 * Browser (push) notifications for this device. The permission prompt opens only from the button: never on
 * page load. Every state the browser can be in is explained, and the rest of the app works the same in all of them.
 */
export function PushNotificationsCard({ compact = false }: { compact?: boolean }) {
  const { status, busy, error, enable, disable } = usePushNotifications();

  if (status === 'checking' || status === 'unconfigured') return null; // nothing the member can act on
  if (compact && status !== 'off') return null; // the in-page prompt only offers to turn it on

  return (
    <div className="push-card" role="group" aria-labelledby="push-card-title">
      <h3 id="push-card-title" className="push-card__title">
        {t('Notifications on this device')}
      </h3>
      {error && <Alert tone="error">{error}</Alert>}

      {status === 'unsupported' && (
        <p className="form-note">
          {t('This browser can’t show SoulM notifications (it needs a secure connection and support for web push). You’ll still see everything in Notifications here.')}
        </p>
      )}

      {status === 'denied' && (
        <p className="form-note">
          {t('Notifications are blocked for this site. To get them, allow notifications for SoulM in your browser’s site settings, then come back here.')}
        </p>
      )}

      {status === 'off' && (
        <>
          <p className="form-note">
            {t('Get a notification on this device when you have a new match, like or message, even when SoulM isn’t open. Your browser will ask for permission.')}
          </p>
          <Button onClick={() => void enable()} loading={busy}>
            {t('Turn on notifications')}
          </Button>
        </>
      )}

      {status === 'on' && (
        <>
          <p className="form-note">
            {rich('{span} This device gets your notifications, like every other device where you turned them on. They stop here when you log out or turn them off.', { span: <span className="badge badge--ok">{t('On')}</span> })}
          </p>
          <Button variant="secondary" onClick={() => void disable()} loading={busy}>
            {t('Turn off on this device')}
          </Button>
        </>
      )}
    </div>
  );
}
