import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { ChatMessage, ConversationSummary } from '@/types/social';

const UPLOAD_TIMEOUT_MS = 60_000; // one photo of up to 5 MB, plus the automatic check on the server

/**
 * POST /api/conversations/{userId}: get or create the conversation with a matched user and return
 * its id. 400 INVALID_REQUEST (generic message) when the two are not matched and have no earlier conversation.
 */
export async function openConversation(otherUserId: number, signal?: AbortSignal): Promise<number> {
  const { data } = await http.post<number>(`/api/conversations/${otherUserId}`, null, { signal });
  return data;
}

/** GET /api/messages/{conversationId}: newest first. Page 0 is the latest page. 404 when no longer reachable. */
export async function listMessages(conversationId: number, params: PageParams, signal?: AbortSignal): Promise<Page<ChatMessage>> {
  const { data } = await http.get<Page<ChatMessage>>(`/api/messages/${conversationId}`, { params, signal });
  return data;
}

/**
 * GET /api/conversations (F8): the caller's conversations whose other member is still visible (approved, not
 * banned, not deleted, no block), most recently active first (the server's order; a sort is ignored), with the
 * newest message, the caller's unread count and whether the two are still matched (false: read-only).
 */
export async function listConversations(params: PageParams, signal?: AbortSignal): Promise<Page<ConversationSummary>> {
  const { data } = await http.get<Page<ConversationSummary>>('/api/conversations', { params, signal });
  return data;
}

/** GET /api/conversations/unread-count (F8): unread messages over the same conversations, a bare number. */
export async function getUnreadMessageCount(signal?: AbortSignal): Promise<number> {
  const { data } = await http.get<number>('/api/conversations/unread-count', { signal });
  return data;
}

/**
 * PUT /api/conversations/{id}/read (F8): marks the other member's messages as read (204). When anything changed
 * the conversation's topic carries {type: "READ", conversationId, readerId, lastReadMessageId}. 404 like the history.
 */
export async function markConversationRead(conversationId: number, signal?: AbortSignal): Promise<void> {
  await http.put(`/api/conversations/${conversationId}/read`, null, { signal });
}

/**
 * POST /api/conversations/{id}/images (F8), multipart part `image` (JPG or PNG, at most 5 MB): 201 with the saved
 * message, which the server also broadcasts on the topic. Only a photo its automatic check approves is accepted
 * (422 CONTENT_POLICY_VIOLATION otherwise, also when the check is unavailable); 403 MESSAGING_NOT_ALLOWED when
 * the conversation is read-only or the other member can't receive messages; 429 over 20 photos per 10 minutes.
 */
export async function sendPhotoMessage(conversationId: number, file: File, signal?: AbortSignal): Promise<ChatMessage> {
  const body = new FormData();
  body.append('image', file);
  const { data } = await http.post<ChatMessage>(`/api/conversations/${conversationId}/images`, body, { signal, timeout: UPLOAD_TIMEOUT_MS });
  return data;
}

/**
 * PUT /api/messages/{messageId} (V15; a message id, unlike GET /api/messages/{conversationId}): the sender changes
 * the text of their own text message. 200 with the message (editedAt set). 403 ACCESS_DENIED for someone else's
 * message, 409 when it was deleted, 400 for a photo or an empty text (fieldErrors.content), 403
 * MESSAGING_NOT_ALLOWED when the conversation is read-only. The topic also carries {type: "MESSAGE_UPDATED"}.
 */
export async function editMessage(messageId: number, content: string, signal?: AbortSignal): Promise<ChatMessage> {
  const { data } = await http.put<ChatMessage>(`/api/messages/${messageId}`, { content }, { signal });
  return data;
}

/**
 * DELETE /api/messages/{messageId} (V15): the sender deletes their own message (204, also when already deleted).
 * Its text and photo are gone for both members; the topic carries {type: "MESSAGE_DELETED", message}.
 */
export async function deleteMessage(messageId: number, signal?: AbortSignal): Promise<void> {
  await http.delete(`/api/messages/${messageId}`, { signal });
}
