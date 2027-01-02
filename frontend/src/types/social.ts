import type { Alcohol, BodyType, Diet, Gender, ModerationStatus, PhotoRejectionReason, RelationshipType, Smoking } from './enums';
import type { PublicProfile } from './user';

/** com.datingapp.backend.dto.ImageDTO. `imageUrl` is a relative path such as /uploads/<uuid>.jpg. */
export interface ImageDto {
  id: number;
  imageUrl: string;
  moderationStatus: ModerationStatus | null;
}

/** An own photo from GET /api/users/me/images (Phase 7): a REJECTED one has no URL because its file was deleted. */
export interface OwnImage {
  id: number;
  imageUrl: string | null;
  moderationStatus: ModerationStatus | null;
  /** V17: why it was rejected; null for older rejections. */
  rejectionReason?: PhotoRejectionReason | null;
}

/** com.datingapp.backend.dto.User.NearbyUserDTO. `distance` is whole kilometres, rounded up, at least 1 (never finer). */
export interface NearbyUser {
  id: number;
  username: string;
  firstName: string | null;
  lastName: string | null;
  age: number | null; // completed years; the date of birth is never sent (Phase 6a)
  gender: Gender | null;
  height: number | null;
  bodyType: BodyType | null;
  location: string | null;
  distance: number | null;
  relationshipType: RelationshipType | null;
  alcohol: Alcohol | null;
  smoke: Smoking | null;
  diet: Diet | null;
  shorterBio: string | null;
  hobbies: string | null;
  favoriteMusic: string | null;
  weekendPlans: string | null;
  /** A moderator compared a live selfie with the photos (V19). */
  verified?: boolean;
  /** May be null or empty: the mapper that fills this DTO did not populate images in the version supplied. */
  images: ImageDto[] | null;
}

/** Like.UserLikeDTO. `id` is the like's id, which is what DELETE /api/likes/{id} needs. */
export interface UserLike {
  id: number;
  likedUser: PublicProfile;
  likedAt: string;
}

/** Match.MatchDTO. `user` is the other person. */
export interface Match {
  id: number;
  user: PublicProfile;
  matchedAt: string;
}

/** Message.GetMessageDTO. `sentAt` is a LocalDateTime without a zone. */
export interface ChatMessage {
  id: number;
  conversationId: number;
  senderId: number;
  content: string;
  sentAt: string;
  isImage: boolean | null;
  isRead: boolean | null;
  /** F8: echoed once in the live broadcast for the sender's own message (never in the history). */
  clientMessageId?: string | null;
  /** V15: when the sender last edited the text; null when never edited. */
  editedAt?: string | null;
  /** V15: deleted by the sender. Content is then empty and isImage false; only its place remains. */
  deleted?: boolean;
}

/** Message.ConversationSummaryDTO, one entry of GET /api/conversations (F8). */
export interface ConversationSummary {
  id: number;
  otherUser: PublicProfile;
  /** Null while the conversation has no message. A photo has isImage true and an empty preview (no URL). */
  lastMessage: { id: number; senderId: number; preview: string; isImage: boolean | null; sentAt: string; deleted?: boolean } | null;
  lastMessageAt: string | null;
  unreadCount: number;
  /** False after an unmatch: the conversation can be read but not written to. */
  matched: boolean;
}

/**
 * Message.ChatErrorDTO, sent to the sender's own /user/queue/errors when a STOMP send fails (F8).
 * clientMessageId is null when the payload could not be read.
 */
export interface ChatError {
  code: 'VALIDATION_FAILED' | 'NOT_FOUND' | 'NOT_MATCHED' | 'RECIPIENT_UNAVAILABLE' | 'SENDER_BANNED' | 'RATE_LIMITED' | 'NOT_ALLOWED' | 'INTERNAL_ERROR' | (string & {});
  message: string;
  clientMessageId: string | null;
}

/**
 * Message.SendMessageDTO. conversationId, content and isImage are required; content is at most 2000 characters;
 * isImage must be false (photos use the upload). clientMessageId (F8): optional, [A-Za-z0-9_-], at most 64.
 */
export interface SendMessageRequest {
  conversationId: number;
  content: string;
  isImage: false;
  clientMessageId?: string;
}

/** Complaint.ComplaintCreateDTO: complainedId required, reason 10-1000 characters. */
export interface ComplaintCreateRequest {
  complainedId: number;
  reason: string;
}
