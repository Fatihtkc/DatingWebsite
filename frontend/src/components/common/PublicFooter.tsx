import { Link } from 'react-router';
import { ROUTES } from '@/routes';
import { Logo } from './Logo';

export function PublicFooter() {
  return (
    <footer className="site-footer">
      <div className="container site-footer__inner">
        <div className="stack">
          <Logo />
          <p className="site-footer__tagline">Meet people near you. Talk once you both say yes.</p>
        </div>
        <nav aria-label="Footer">
          <ul className="site-footer__links">
            <li>
              <Link to={ROUTES.login}>Log in</Link>
            </li>
            <li>
              <Link to={ROUTES.signup}>Sign up</Link>
            </li>
            <li>
              <Link to={ROUTES.forgotPassword}>Forgot your password?</Link>
            </li>
          </ul>
        </nav>
        <div className="site-footer__legal">
          <p>Photos on these pages are illustrative stock photos of models, not SoulM members.</p>
          <p>&copy; {new Date().getFullYear()} SoulM</p>
        </div>
      </div>
    </footer>
  );
}
