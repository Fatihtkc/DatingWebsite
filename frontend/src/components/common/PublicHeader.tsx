import { Link } from 'react-router';
import { roleHome } from '@/features/auth/routing';
import { useAuth } from '@/features/auth/useAuth';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';
import { Logo } from './Logo';

export function PublicHeader() {
  const { state } = useAuth();
  return (
    <header className="site-header">
      <div className="container site-header__inner">
        <Link to={ROUTES.home} className="site-header__home" aria-label={t('SoulM home')}>
          <Logo />
        </Link>
        <nav className="site-header__nav" aria-label={t('Account')}>
          {state.status === 'authenticated' && (
            <Link to={roleHome(state.session.role)} className="btn btn--primary">
              {t('Open SoulM')}
            </Link>
          )}
          {(state.status === 'anonymous' || state.status === 'error') && (
            <>
              <Link to={ROUTES.login} className="btn btn--ghost">
                {t('Log in')}
              </Link>
              <Link to={ROUTES.signup} className="btn btn--primary">
                {t('Sign up')}
              </Link>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
