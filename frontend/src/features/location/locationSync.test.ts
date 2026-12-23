import { beforeEach, describe, expect, it } from 'vitest';
import { markSyncedThisSession, wasSyncedThisSession } from './locationSync';

describe('location sync flag', () => {
  beforeEach(() => window.sessionStorage.clear());

  it('starts unsynced and remembers a sync for the session', () => {
    expect(wasSyncedThisSession()).toBe(false);
    markSyncedThisSession();
    expect(wasSyncedThisSession()).toBe(true);
  });

  it('stores a flag only, never coordinates', () => {
    markSyncedThisSession();
    const stored = Object.keys(window.sessionStorage).map((key) => window.sessionStorage.getItem(key));
    expect(stored).toEqual(['1']);
  });
});
