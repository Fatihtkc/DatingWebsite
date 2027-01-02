import { Outlet, useLocation } from 'react-router';
import { StockPhoto, STOCK_PHOTO_NOTE } from '@/components/public/StockPhoto';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';

/**
 * Log in, sign-up and password recovery: the form on one side and, from 56rem, a stock photo on the other. The photo
 * is decorative (the form says everything) and its caption says it shows models, not members. Phones get the form only.
 */
export function AuthLayout() {
  const { pathname } = useLocation();
  const photo = pathname.startsWith(ROUTES.signup) ? 'signup' : 'login';

  return (
    <div className="auth-shell">
      <div className="auth-shell__panel">
        <Outlet />
      </div>
      <figure className="auth-shell__visual">
        <StockPhoto name={photo} decorative sizes="(min-width: 56rem) 45vw, 1px" className="auth-shell__photo" />
        <div className="auth-shell__quote">
          <p className="auth-shell__line">{t('Meet people near you. Talk once you both say yes.')}</p>
          <figcaption className="photo-credit photo-credit--on-dark">{STOCK_PHOTO_NOTE}</figcaption>
        </div>
      </figure>
    </div>
  );
}
