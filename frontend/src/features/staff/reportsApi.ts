import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { Role } from '@/types/enums';

export interface ActivityCounts {
  signUps: number;
  likes: number;
  matches: number;
  messages: number;
}

/** ActivityReportDTO. `daily` has every day of the period, oldest first. Only what still exists is counted. */
export interface ActivityReport {
  days: number;
  from: string;
  activeMembers: number;
  current: ActivityCounts;
  previous: ActivityCounts;
  daily: (ActivityCounts & { date: string })[];
}

export type QueueType = 'MEMBERS' | 'PHOTOS' | 'VERIFICATIONS' | 'COMPLAINTS' | 'APPEALS';

/** TeamReportDTO. `oldestSince` and `medianMinutes` are null when there is nothing to tell. */
export interface TeamReport {
  days: number;
  queues: { type: QueueType; waiting: number; oldestSince: string | null; medianMinutes: number | null }[];
  staff: { type: Role; id: number; name: string | null; members: number; photos: number; verifications: number; complaints: number; appeals: number; total: number }[];
}

/** StaffActionDTO. A member's name is not recorded; `actorId` is null when the server did it. */
export interface StaffAction {
  id: number;
  action: 'HIRED' | 'UPDATED' | 'EMAIL_CHANGED' | 'REMOVED' | 'TWO_FACTOR_RESET';
  targetType: Role;
  targetId: number;
  targetName: string | null;
  actorId: number | null;
  actorName: string | null;
  doneAt: string;
}

/** GET /api/stats/activity?days= (MANAGER), 7 to 365 days. */
export async function getActivityReport(days: number, signal?: AbortSignal): Promise<ActivityReport> {
  const { data } = await http.get<ActivityReport>('/api/stats/activity', { params: { days }, signal });
  return data;
}

/** GET /api/stats/team?days= (MANAGER): the moderation queues and who decided how much. */
export async function getTeamReport(days: number, signal?: AbortSignal): Promise<TeamReport> {
  const { data } = await http.get<TeamReport>('/api/stats/team', { params: { days }, signal });
  return data;
}

/** GET /api/admin/staff-actions (MANAGER), newest first. */
export async function listStaffActions(params: PageParams, signal?: AbortSignal): Promise<Page<StaffAction>> {
  const { data } = await http.get<Page<StaffAction>>('/api/admin/staff-actions', { params, signal });
  return data;
}
