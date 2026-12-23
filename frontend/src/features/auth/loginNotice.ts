const NOTICE_KEY = 'soulm.loginNotice';

export type LoginNotice = 'password-changed';

/*
 * A one-shot message for the login page, for flows that end the session on purpose (a staff password change
 * ends every session of the account, this one included). sessionStorage holds only the notice name.
 * Reading and clearing are separate so the page can read during render (React may run initialisers twice
 * in StrictMode) and clear in an effect.
 */

export function setLoginNotice(notice: LoginNotice): void {
  try {
    window.sessionStorage.setItem(NOTICE_KEY, notice);
  } catch {
    // not shown: the person still lands on the login page
  }
}

export function readLoginNotice(): LoginNotice | null {
  try {
    return window.sessionStorage.getItem(NOTICE_KEY) === 'password-changed' ? 'password-changed' : null;
  } catch {
    return null;
  }
}

export function clearLoginNotice(): void {
  try {
    window.sessionStorage.removeItem(NOTICE_KEY);
  } catch {
    // ignore
  }
}
