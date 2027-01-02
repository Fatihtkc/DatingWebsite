import { Link } from 'react-router';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';
import { LanguagePicker } from './LanguagePicker';
import { Logo } from './Logo';

export function PublicFooter() {
  return (
    <footer className="site-footer">
      <div className="container site-footer__inner">
        <div className="stack">
          <Logo />
          <p className="site-footer__tagline">{t('Meet people near you. Talk once you both say yes.')}</p>
        </div>
        <nav aria-label={t('Footer')}>
          <ul className="site-footer__links">
            <li>
              <Link to={ROUTES.login}>{t('Log in')}</Link>
            </li>
            <li>
              <Link to={ROUTES.signup}>{t('Sign up')}</Link>
            </li>
            <li>
              <Link to={ROUTES.forgotPassword}>{t('Forgot your password?')}</Link>
            </li>
          </ul>
        </nav>
        <LanguagePicker className="language-picker--dark" />
        <div className="site-footer__legal">
          <p>{t('Photos on these pages are illustrative stock photos of models, not SoulM members.')}</p>
          <p>{t('© {getFullYear} SoulM', { getFullYear: new Date().getFullYear() })}</p>
        </div>
      </div>
    </footer>
  );
}
