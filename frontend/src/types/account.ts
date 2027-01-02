import type { AccountDecisionType, BanReason, ComplaintResolution, NotificationType, PhotoRejectionReason } from './enums';
import type { ImageDto } from './social';

/**
 * Notification.NotificationDTO. The Java field is `boolean isRead`; Lombok names the accessors
 * isRead()/setRead(), so Jackson's property is `read`.
 * `relatedEntityId` is the id of the LIKE, MATCH or MESSAGE row (not a user or conversation id), so it
 * cannot be used to open a profile or a chat.
 */
export interface NotificationItem {
  id: number;
  type: NotificationType;
  title: string | null;
  body: string | null;
  relatedEntityId: number | null;
  read: boolean;
  createdAt: string;
}

/** User.UserAdminDTO, what moderators and managers see. */
export interface UserAdmin {
  id: number;
  username: string;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  approved: boolean;
  banned: boolean;
  /** V17: why, while banned. */
  banReason?: BanReason | null;
  confirmed: boolean;
  personalityScore: number;
  images: ImageDto[] | null;
}

/** ComplaintStatus (V10, F11). */
export const ComplaintStatus = { OPEN: 'OPEN', RESOLVED: 'RESOLVED' } as const;
export type ComplaintStatus = (typeof ComplaintStatus)[keyof typeof ComplaintStatus];

/** ComplaintCategory (V14): a report about a member (the report form) or about a photo received in a chat. */
export const ComplaintCategory = { PROFILE: 'PROFILE', CHAT_PHOTO: 'CHAT_PHOTO' } as const;
export type ComplaintCategory = (typeof ComplaintCategory)[keyof typeof ComplaintCategory];

/**
 * Complaint.ComplaintDTO. images: every evidence image, in upload order (staff only); for a CHAT_PHOTO report, the
 * copy of the reported photo. A party is null when that member's row is gone (complaints from before account
 * tombstones). resolvedBy*: the staff account that resolved it. reason: optional for chat photo reports (V14).
 */
export interface Complaint {
  id: number;
  complainant: UserAdmin | null;
  complained: UserAdmin | null;
  reason: string | null;
  complaintDate: string;
  images: ImageDto[] | null;
  status: ComplaintStatus;
  resolvedAt: string | null;
  resolvedByType: 'MODERATOR' | 'MANAGER' | null;
  resolvedById: number | null;
  /** V17: the outcome. Complaints resolved earlier have none, only perhaps a note. */
  resolution?: ComplaintResolution | null;
  resolutionNote: string | null;
  /** V14. Older servers did not send it: treat a missing value as PROFILE. */
  category?: ComplaintCategory | null;
  /** V14: the reported chat message (CHAT_PHOTO); it may have been deleted since. */
  messageId?: number | null;
}

/** Moderator.ModeratorUpdateDTO and Manager.ManagerUpdateDTO share this shape (every field except id may be null). */
export interface StaffProfile {
  id: number;
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  birthDate: string | null;
  startDate: string | null;
  phone: string | null;
  imageUrl: string | null;
}

/**
 * An element of GET /api/moderation/pending-images (PendingImageDTO since Phase 7). Fields are kept
 * optional where the backend may leave them out, and validated defensively in moderationApi.ts.
 */
export interface PendingImage {
  id: number;
  imageUrl: string;
  user: { id?: number | null; username?: string | null; firstName?: string | null } | null;
}

/** ModerationStatus as the photo review history reports it (V14). */
export type PhotoStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

/**
 * An element of GET /api/moderation/image-reviews (PhotoReviewDTO, V14): one moderator decision that
 * changed a photo. imageUrl is served to staff only while the photo exists and is not rejected.
 */
export interface PhotoReview {
  id: number;
  imageId: number;
  imageUrl: string | null;
  user: { id?: number | null; username?: string | null; firstName?: string | null } | null;
  previousStatus: PhotoStatus;
  decision: PhotoStatus;
  /** V17: set for a rejection. */
  reason: PhotoRejectionReason | null;
  reviewer: { type: 'MODERATOR' | 'MANAGER'; id: number; name: string | null };
  reviewedAt: string;
}

/** Notification.NotificationSettingsDTO (Phase 9). PUT replaces all three; each one is required. */
export interface NotificationSettings {
  matchNotificationsEnabled: boolean;
  messageNotificationsEnabled: boolean;
  likeNotificationsEnabled: boolean;
}

/** Stats.UserStatsDTO, GET /api/stats (MODERATOR, MANAGER). Deleted accounts excluded; `averageAge` is the mean of completed years (F12). */
export interface UserStats {
  totalUsers: number | null;
  averageAge: number | null;
  genderDistribution: ReadonlyArray<{ gender: string | null; count: number | null }> | null;
  relationshipTypes: ReadonlyArray<{ relationshipType: string | null; count: number | null }> | null;
}

/** GET /api/moderation/users/{id} (V17): a member as staff see them, with the last decisions about the account, newest first. */
export interface MemberReview {
  member: UserAdmin;
  decisions: ReadonlyArray<{
    id: number;
    decision: AccountDecisionType;
    reason: BanReason | null;
    reviewer: { type: 'MODERATOR' | 'MANAGER'; id: number; name: string | null };
    decidedAt: string;
  }>;
}

/** What a manager sends to hire (ModeratorCreateDTO / ManagerCreateDTO) or update (…UpdateDTO) a staff account. */
export interface StaffAccountRequest {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  birthDate: string | null;
  startDate: string | null;
  /** Only when hiring. */
  password?: string;
}
