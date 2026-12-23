const SYNCED_KEY = 'soulm.location.syncedThisSession';

/*
 * The server allows 10 location updates per hour, so Discover sends the browser's position automatically
 * at most once per browser session; the "Update my location" button always sends. sessionStorage holds
 * only a flag, never coordinates.
 */

export function wasSyncedThisSession(): boolean {
  try {
    return window.sessionStorage.getItem(SYNCED_KEY) === '1';
  } catch {
    return false;
  }
}

export function markSyncedThisSession(): void {
  try {
    window.sessionStorage.setItem(SYNCED_KEY, '1');
  } catch {
    // not persisted: at worst one more automatic update in this session
  }
}
