import { Link } from 'react-router';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';

export function NotFoundPage() {
  usePageTitle(t('Page not found'));
  return (
    <div className="container auth-page">
      <h1 className="auth-page__title">{t('We can’t find that page')}</h1>
      <p className="auth-page__lead">{t('The link may be broken, or the page may have moved.')}</p>
      <Link to={ROUTES.home} className="btn btn--primary">
        {t('Go to the home page')}
      </Link>
    </div>
  );
}
