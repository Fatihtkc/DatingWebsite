/**
 * What the browser keeps about a session.
 *
 *  - Access token (15 min): module memory only. Lost on reload, recovered with the refresh cookie.
 *  - Refresh token (30 days): an HttpOnly cookie that only the server sets and reads (SessionCookies). No script can
 *    see it, so an XSS bug cannot steal a session that outlives the page.
 *  - SESSION_KEY in localStorage: a marker, not a secret. It says that this browser has a session, so visitors
 *    without one cause no refresh request, and removing it logs the other tabs out.
 *
 * Passwords, codes and reset tokens are never stored.
 */
export const SESSION_KEY = 'soulm.session';

/** Held the refresh token itself before it moved into the cookie. */
const LEGACY_REFRESH_TOKEN_KEY = 'soulm.refreshToken';

let accessToken: string | null = null;

function storage<T>(access: (local: Storage) => T, fallback: T): T {
  try {
    return access(window.localStorage);
  } catch {
    return fallback; // storage disabled (private mode): the session simply won't survive a reload
  }
}

storage((local) => local.removeItem(LEGACY_REFRESH_TOKEN_KEY), undefined);

export const tokenStore = {
  getAccessToken: (): string | null => accessToken,
  hasSession: (): boolean => storage((local) => local.getItem(SESSION_KEY) !== null, false),
  start(token: string): void {
    accessToken = token;
    storage((local) => local.setItem(SESSION_KEY, '1'), undefined);
  },
  clear(): void {
    accessToken = null;
    storage((local) => local.removeItem(SESSION_KEY), undefined);
  },
};
