import { beforeEach, describe, expect, it } from 'vitest';
import { clearLoginNotice, readLoginNotice, setLoginNotice } from './loginNotice';

describe('login notice', () => {
  beforeEach(() => window.sessionStorage.clear());

  it('is read until cleared, so a double render still sees it', () => {
    expect(readLoginNotice()).toBeNull();
    setLoginNotice('password-changed');
    expect(readLoginNotice()).toBe('password-changed');
    expect(readLoginNotice()).toBe('password-changed');
    clearLoginNotice();
    expect(readLoginNotice()).toBeNull();
  });

  it('ignores unknown values', () => {
    window.sessionStorage.setItem('soulm.loginNotice', 'something-else');
    expect(readLoginNotice()).toBeNull();
  });
});
