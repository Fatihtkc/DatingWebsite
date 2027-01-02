import { Link } from 'react-router';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';
import { Alert } from './Alert';
import { Button } from './Button';

type PageStatusProps = { kind: 'loading' } | { kind: 'error'; onRetry: () => void };

/** Full-width placeholder shown while the session is being restored. */
export function PageStatus(props: PageStatusProps) {
  if (props.kind === 'loading') {
    return (
      <div className="container page-status" role="status" aria-live="polite">
        <span className="btn__spinner page-status__spinner" aria-hidden="true" />
        <p>{t('Loading…')}</p>
      </div>
    );
  }
  return (
    <div className="container auth-page">
      <h1 className="auth-page__title">{t('We couldn’t restore your session')}</h1>
      <Alert tone="error">{t('We couldn’t reach SoulM to check that you are still signed in.')}</Alert>
      <div className="auth-page__actions">
        <Button onClick={props.onRetry}>{t('Try again')}</Button>
        <Link to={ROUTES.login} className="btn btn--ghost">
          {t('Go to log in')}
        </Link>
      </div>
    </div>
  );
}
