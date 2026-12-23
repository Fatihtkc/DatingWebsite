import { Link, NavLink, Outlet, useNavigate } from 'react-router';
import { Button } from '@/components/common/Button';
import { Icon, type IconName } from '@/components/common/Icon';
import { Logo } from '@/components/common/Logo';
import { ChatProvider } from '@/features/chat/ChatProvider';
import { NotificationBell } from '@/features/notifications/NotificationBell';
import { disablePushOnSignOut } from '@/features/push/webPush';
import { usePushSession } from '@/features/push/usePushSession';
import { useUnreadMessageCount } from '@/features/messages/useConversations';
import { useAuth } from '@/features/auth/useAuth';
import { APP_ROUTES, ROUTES } from '@/routes';
import { cx } from '@/utils/cx';

const NAV: ReadonlyArray<{ to: string; label: string; icon: IconName; secondary?: boolean }> = [
  { to: APP_ROUTES.discover, label: 'Discover', icon: 'discover' },
  { to: APP_ROUTES.likes, label: 'Likes', icon: 'likes' },
  { to: APP_ROUTES.matches, label: 'Matches', icon: 'matches' },
  { to: APP_ROUTES.conversations, label: 'Messages', icon: 'messages' },
  { to: APP_ROUTES.profile, label: 'Profile', icon: 'profile' },
  // On phones Settings moves to the header (gear), so the tab bar keeps five items.
  { to: APP_ROUTES.settings, label: 'Settings', icon: 'settings', secondary: true },
];

/** Chrome for the signed-in member area. */
export function UserLayout() {
  const { state, signOut } = useAuth();
  const navigate = useNavigate();
  const push = usePushSession(state.status === 'authenticated' ? state.session.userId : null);
  const unreadMessages = useUnreadMessageCount().data ?? 0;

  return (
    <ChatProvider>
      <a href="#main" className="skip-link">
        Skip to content
      </a>
      <header className="app-header app-header--member">
        <div className="container app-header__inner">
          <Link to={APP_ROUTES.home} aria-label="SoulM home" className="site-header__home">
            <Logo />
          </Link>
          <nav className="app-nav" aria-label="Main">
            {NAV.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                className={({ isActive }) => cx('app-nav__link', item.secondary && 'app-nav__link--secondary', isActive && 'is-active')}
              >
                <Icon name={item.icon} className="icon app-nav__icon" />
                <span>{item.label}</span>
                {item.to === APP_ROUTES.conversations && unreadMessages > 0 && (
                  <span className="count app-nav__count" aria-label={`${unreadMessages} unread`}>
                    {unreadMessages > 99 ? '99+' : unreadMessages}
                  </span>
                )}
              </NavLink>
            ))}
          </nav>
          <div className="app-header__actions">
            <NotificationBell />
            {/* Below 64rem Settings leaves the tab bar (five items) and sits here as a gear. */}
            <NavLink to={APP_ROUTES.settings} className="btn btn--ghost btn--icon app-header__settings" aria-label="Settings">
              <Icon name="settings" />
            </NavLink>
            <Button
              variant="ghost"
              onClick={() => {
                navigate(ROUTES.home, { replace: true }); // leave the guarded area first, so no redirect to /login
                // Stop pushes to this browser first (bounded, best effort), so a shared device stops showing them.
                void disablePushOnSignOut().finally(() => void signOut());
              }}
            >
              Log out
            </Button>
          </div>
        </div>
      </header>
      <main id="main" tabIndex={-1} className="app-main">
        <Outlet />
      </main>
      {push.notice && (
        <div className="push-toast" role="status" aria-live="polite">
          <div className="push-toast__text">
            <strong>{push.notice.title}</strong>
            {push.notice.body && <span>{push.notice.body}</span>}
          </div>
          <Link to={APP_ROUTES.notifications} className="btn btn--secondary" onClick={push.dismiss}>
            View
          </Link>
          <button type="button" className="btn btn--ghost btn--icon push-toast__close" aria-label="Dismiss notification" onClick={push.dismiss}>
            &times;
          </button>
        </div>
      )}
    </ChatProvider>
  );
}
