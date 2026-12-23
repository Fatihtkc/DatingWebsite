import { useAuth } from '@/features/auth/useAuth';
import { staffRoutesFor, type StaffRoutes } from '@/routes';
import { Role } from '@/types/enums';

export interface StaffArea {
  role: typeof Role.MODERATOR | typeof Role.MANAGER;
  routes: StaffRoutes;
  /** Approve/ban endpoints and complaint deletion admit moderators only; managers change flags instead. */
  isModerator: boolean;
}

/**
 * Which staff area the signed-in account is in. Shared pages use it for their links and to offer only what
 * the backend lets this role do (the backend checks again on every request).
 */
export function useStaffArea(): StaffArea {
  const { state } = useAuth();
  const role = state.status === 'authenticated' && state.session.role === Role.MANAGER ? Role.MANAGER : Role.MODERATOR;
  return { role, routes: staffRoutesFor(role), isModerator: role === Role.MODERATOR };
}
