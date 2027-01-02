export const ROUTES = {
  home: '/',
  login: '/login',
  signup: '/signup',
  forgotPassword: '/forgot-password',
  resetPassword: '/reset-password',
} as const;

/** Signed-in member area. */
export const APP_ROUTES = {
  home: '/app',
  discover: '/app/discover',
  likes: '/app/likes',
  matches: '/app/matches',
  conversations: '/app/conversations',
  user: (id: number) => `/app/users/${id}`,
  conversation: (otherUserId: number) => `/app/conversations/${otherUserId}`,
  profile: '/app/profile',
  notifications: '/app/notifications',
  settings: '/app/settings',
  editProfile: '/app/settings/profile',
  blockedUsers: '/app/settings/blocked',
} as const;

/** Moderator area. */
export const MODERATOR_ROUTES = {
  home: '/moderator',
  pendingUsers: '/moderator/pending-users',
  pendingImages: '/moderator/pending-images',
  photoReviews: '/moderator/photo-reviews',
  verifications: '/moderator/verifications',
  complaints: '/moderator/complaints',
  appeals: '/moderator/appeals',
  complaint: (id: number) => `/moderator/complaints/${id}`,
  users: '/moderator/users',
  user: (id: number) => `/moderator/users/${id}`,
  profile: '/moderator/profile',
  password: '/moderator/settings/password',
} as const;

/** Manager area. Managers have no member-approval queue and no statistics: those endpoints admit moderators only. */
export const MANAGER_ROUTES = {
  home: '/manager',
  moderators: '/manager/moderators',
  managers: '/manager/managers',
  staffActions: '/manager/staff-history',
  reports: '/manager/reports',
  users: '/manager/users',
  user: (id: number) => `/manager/users/${id}`,
  pendingImages: '/manager/photos',
  photoReviews: '/manager/photo-reviews',
  verifications: '/manager/verifications',
  complaints: '/manager/complaints',
  appeals: '/manager/appeals',
  complaint: (id: number) => `/manager/complaints/${id}`,
  profile: '/manager/profile',
  password: '/manager/settings/password',
} as const;

/** The pages moderators and managers share, with the links each area uses. */
export interface StaffRoutes {
  home: string;
  users: string;
  user: (id: number) => string;
  pendingImages: string;
  photoReviews: string;
  verifications: string;
  complaints: string;
  appeals: string;
  complaint: (id: number) => string;
  profile: string;
}

export function staffRoutesFor(role: 'MODERATOR' | 'MANAGER'): StaffRoutes {
  return role === 'MANAGER' ? MANAGER_ROUTES : MODERATOR_ROUTES;
}
