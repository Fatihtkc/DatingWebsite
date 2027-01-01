import { http } from '@/api/axiosInstance';
import type { ComplaintCreateRequest } from '@/types/social';

const UPLOAD_TIMEOUT_MS = 120_000;

/**
 * Files a complaint about another member: POST /api/complaints (USER, 5 per hour), multipart with a JSON
 * part named `data` (ComplaintCreateDTO) and optional file parts named `images`. Evidence images go through
 * the same file checks as profile photos (type, size, dimensions) but, since Phase 7, no automatic image
 * moderation: evidence is shown to staff only.
 */
/**
 * Reports a photo received in a chat: POST /api/complaints/chat-photo {conversationId, messageId, reason?} (USER,
 * 10 per hour; V14). 201: moderators see it under chat photo reports, with a copy of the photo; the sender is not
 * told who reported it. 404: not in this conversation, a block, or not a photo of it; 400: one's own photo; 409:
 * already reported by this member. reason: optional, at most 1000 characters.
 */
export async function reportChatPhoto(conversationId: number, messageId: number, reason: string, signal?: AbortSignal): Promise<void> {
  const trimmed = reason.trim();
  await http.post('/api/complaints/chat-photo', { conversationId, messageId, reason: trimmed === '' ? null : trimmed }, { signal });
}

export async function createComplaint(request: ComplaintCreateRequest, evidence: readonly File[], signal?: AbortSignal): Promise<void> {
  const body = new FormData();
  body.append('data', new Blob([JSON.stringify(request)], { type: 'application/json' })); // without this type Spring answers 415
  for (const file of evidence) body.append('images', file);
  await http.post('/api/complaints', body, { signal, timeout: UPLOAD_TIMEOUT_MS });
}
