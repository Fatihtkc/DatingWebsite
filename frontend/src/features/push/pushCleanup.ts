import type { AuthState } from '@/features/auth/authContext';
import { Role } from '@/types/enums';

/**
 * Whether this browser must stop holding a member's push registration, given the session state and the member who
 * turned push on here (`soulm.push.owner`). Covers every way a session ends, not only the logout button:
 *  - anonymous: logged out, the session expired or was refused (password changed elsewhere, ban, deleted account),
 *    or another tab logged out; a browser nobody is signed in to must not show anyone's notifications;
 *  - a staff account signed in (staff pages never use push);
 *  - another member signed in.
 * Not while loading or after a network error: the member may still be signed in.
 */
export function shouldReleasePush(state: AuthState, owner: string | null): boolean {
  if (owner === null) return false;
  if (state.status === 'anonymous') return true;
  if (state.status !== 'authenticated') return false;
  return state.session.role !== Role.USER || String(state.session.userId) !== owner;
}
