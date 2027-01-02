import { useEffect, useId, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router';
import { Button } from '@/components/common/Button';
import { LanguagePicker } from '@/components/common/LanguagePicker';
import { Logo } from '@/components/common/Logo';
import { useAuth } from '@/features/auth/useAuth';
import { t } from '@/i18n';
import { ROUTES } from '@/routes';
import { cx } from '@/utils/cx';

export interface StaffNavItem {
  to: string;
  label: string;
  /** Match the exact path only (for the overview page). */
  end?: boolean;
}

interface StaffLayoutProps {
  /** Shown next to the logo, for example "Moderator". */
  label: string;
  homeTo: string;
  items: readonly StaffNavItem[];
}

/**
 * Chrome shared by the moderator and manager areas: a dark sidebar from 64rem up; below that a bar with a
 * "Menu" button that shows and hides the same navigation (disclosure pattern: aria-expanded, Escape closes it).
 */
export function StaffLayout({ label, homeTo, items }: StaffLayoutProps) {
  const { signOut } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const panelId = useId();
  const toggleRef = useRef<HTMLButtonElement>(null);
  const [menuOpen, setMenuOpen] = useState(false);

  // A followed link closes the menu on small screens.
  useEffect(() => setMenuOpen(false), [location.pathname]);

  useEffect(() => {
    if (!menuOpen) return;
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setMenuOpen(false);
        toggleRef.current?.focus();
      }
    }
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [menuOpen]);

  const brand = (
    <Link to={homeTo} aria-label={t('SoulM {label} home', { label })} className="staff-brand">
      <Logo />
      <span className="staff-brand__label">{label}</span>
    </Link>
  );

  return (
    <div className="staff-shell">
      <a href="#main" className="skip-link">
        {t('Skip to content')}
      </a>
      <header className="staff-bar">
        {brand}
        <button
          ref={toggleRef}
          type="button"
          className="btn btn--secondary staff-bar__toggle"
          aria-expanded={menuOpen}
          aria-controls={panelId}
          onClick={() => setMenuOpen((open) => !open)}
        >
          {menuOpen ? t('Close menu') : t('Menu')}
        </button>
      </header>
      <aside id={panelId} className={cx('staff-side', menuOpen && 'is-open')}>
        <div className="staff-side__brand">{brand}</div>
        <nav className="staff-nav" aria-label={t('Main')}>
          <ul className="staff-nav__list">
            {items.map((item) => (
              <li key={item.to}>
                <NavLink to={item.to} end={item.end} className={({ isActive }) => cx('staff-nav__link', isActive && 'is-active')}>
                  {item.label}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
        <div className="staff-side__footer">
          <LanguagePicker className="language-picker--dark" />
          <Button
            variant="secondary"
            className="staff-side__logout"
            onClick={() => {
              navigate(ROUTES.home, { replace: true });
              void signOut();
            }}
          >
            {t('Log out')}
          </Button>
        </div>
      </aside>
      <main id="main" tabIndex={-1} className="staff-main">
        <Outlet />
      </main>
    </div>
  );
}
