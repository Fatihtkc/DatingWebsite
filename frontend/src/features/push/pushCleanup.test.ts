import { describe, expect, it } from 'vitest';
import { Role } from '@/types/enums';
import { shouldReleasePush } from './pushCleanup';

const member = (userId: number, role: Role = Role.USER) => ({ status: 'authenticated' as const, session: { userId, role, accountName: 'x' } });

describe('shouldReleasePush', () => {
  it('keeps the registration of the member who is signed in', () => {
    expect(shouldReleasePush(member(7), '7')).toBe(false);
  });

  it('releases it when nobody is signed in (logout, expired or refused session, logout in another tab)', () => {
    expect(shouldReleasePush({ status: 'anonymous', expired: true }, '7')).toBe(true);
    expect(shouldReleasePush({ status: 'anonymous', expired: false }, '7')).toBe(true);
  });

  it('releases it for another member, and for a staff account even with the same numeric id', () => {
    expect(shouldReleasePush(member(8), '7')).toBe(true);
    expect(shouldReleasePush(member(7, Role.MODERATOR), '7')).toBe(true);
    expect(shouldReleasePush(member(7, Role.MANAGER), '7')).toBe(true);
  });

  it('waits while the session is loading or could not be checked, and does nothing without a registration', () => {
    expect(shouldReleasePush({ status: 'loading' }, '7')).toBe(false);
    expect(shouldReleasePush({ status: 'error' }, '7')).toBe(false);
    expect(shouldReleasePush({ status: 'anonymous', expired: true }, null)).toBe(false);
  });
});
