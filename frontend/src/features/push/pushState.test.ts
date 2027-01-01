import { describe, expect, it } from 'vitest';
import { derivePushStatus } from './usePushNotifications';
import { readWorkerMessage } from './usePushSession';

describe('derivePushStatus', () => {
  it('passes configuration and support problems through', () => {
    expect(derivePushStatus('unconfigured', 'granted', '7', 7)).toBe('unconfigured');
    expect(derivePushStatus('unsupported', 'granted', '7', 7)).toBe('unsupported');
  });

  it('is denied when the site is blocked, whoever registered it', () => {
    expect(derivePushStatus('available', 'denied', '7', 7)).toBe('denied');
  });

  it('is on only for the member who turned it on in this browser', () => {
    expect(derivePushStatus('available', 'granted', '7', 7)).toBe('on');
    expect(derivePushStatus('available', 'granted', '8', 7)).toBe('off');
    expect(derivePushStatus('available', 'granted', null, 7)).toBe('off');
    expect(derivePushStatus('available', 'default', '7', 7)).toBe('off');
  });
});

describe('readWorkerMessage', () => {
  it('reads a foreground push and an open request', () => {
    expect(readWorkerMessage({ type: 'soulm:push', title: 'New Match!', body: 'You matched with Ayla' })).toEqual({ type: 'push', title: 'New Match!', body: 'You matched with Ayla' });
    expect(readWorkerMessage({ type: 'soulm:open', path: '/app/notifications' })).toEqual({ type: 'open', path: '/app/notifications' });
  });

  it('ignores anything else, including navigation outside the member area', () => {
    expect(readWorkerMessage({ type: 'soulm:open', path: 'https://evil.example/' })).toBeNull();
    expect(readWorkerMessage({ type: 'soulm:open', path: '/login' })).toBeNull();
    expect(readWorkerMessage({ type: 'other' })).toBeNull();
    expect(readWorkerMessage('soulm:push')).toBeNull();
    expect(readWorkerMessage(null)).toBeNull();
  });
});
