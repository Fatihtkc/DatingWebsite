import type { ChatMessage } from '@/types/social';

/**
 * A message the user has sent that the server has not echoed back yet. The server answers a send by
 * broadcasting the saved message to the conversation topic, with the clientMessageId the client gave it (F8),
 * or with an error on the member's own error queue carrying that same id. So a message is "sending" until one
 * of the two arrives; the timeout stays as a safety net for a dropped connection.
 */
export interface PendingMessage {
  /** Also sent to the server as clientMessageId. */
  tempId: string;
  content: string;
  createdAt: number;
  /** Highest message id the client knew when sending; only newer messages can be the echo. */
  afterId: number;
  status: 'sending' | 'failed';
  /** Why it failed, when the server said (F8). */
  reason?: string;
}

/**
 * How far a copy of a message has come (V15): deleted beats any edit, a later edit beats an earlier one, and an edit
 * beats the original. Copies can arrive in any order (a live edit, then a history page loaded before it).
 */
function revision(message: ChatMessage): number {
  if (message.deleted) return Number.POSITIVE_INFINITY;
  if (!message.editedAt) return 0;
  const time = Date.parse(message.editedAt);
  return Number.isNaN(time) ? 1 : time;
}

/** Union by id (history pages can overlap when new messages arrive), oldest first; the newest revision of each wins. */
export function mergeMessages(...lists: ReadonlyArray<readonly ChatMessage[]>): ChatMessage[] {
  const byId = new Map<number, ChatMessage>();
  for (const list of lists) {
    for (const message of list) {
      const known = byId.get(message.id);
      if (known && revision(known) > revision(message)) continue; // an older copy never replaces a newer one
      // Keep the live copy's clientMessageId when the history copy (which never has one) arrives later.
      byId.set(message.id, known?.clientMessageId && !message.clientMessageId ? { ...message, clientMessageId: known.clientMessageId } : message);
    }
  }
  return [...byId.values()].sort((a, b) => a.id - b.id);
}

/**
 * Drops pending messages that now exist as saved messages from `myUserId`: the one with the same
 * clientMessageId, or (for an echo without one, for example from history after a reconnect) one with the same
 * text sent after it. One saved message per pending one.
 */
export function settlePending(pending: readonly PendingMessage[], messages: readonly ChatMessage[], myUserId: number): PendingMessage[] {
  const consumed = new Set<number>();
  const byClientId = new Map<string, ChatMessage>();
  for (const message of messages) if (message.clientMessageId) byClientId.set(message.clientMessageId, message);
  return pending.filter((item) => {
    const exact = byClientId.get(item.tempId);
    if (exact && exact.senderId === myUserId) {
      consumed.add(exact.id);
      return false;
    }
    const echo = messages.find(
      (message) =>
        message.senderId === myUserId &&
        !message.clientMessageId &&
        message.id > item.afterId &&
        message.content === item.content &&
        !consumed.has(message.id),
    );
    if (echo) {
      consumed.add(echo.id);
      return false;
    }
    return true;
  });
}

/** F8: marks the pending message the server refused as failed, with its reason. Same array when it is not pending. */
export function failPending(pending: PendingMessage[], tempId: string, reason: string): PendingMessage[] {
  if (!pending.some((item) => item.tempId === tempId && item.status === 'sending')) return pending;
  return pending.map((item) => (item.tempId === tempId ? { ...item, status: 'failed', reason } : item));
}

/** Marks messages that have waited too long as failed. Returns the same array when nothing changed. */
export function expirePending(pending: PendingMessage[], now: number, timeoutMs: number): PendingMessage[] {
  let changed = false;
  const next = pending.map((item): PendingMessage => {
    if (item.status === 'sending' && now - item.createdAt >= timeoutMs) {
      changed = true;
      return { ...item, status: 'failed' };
    }
    return item;
  });
  return changed ? next : pending;
}

/** A fresh id for a message (base36 time plus random): [A-Za-z0-9_-], well under the server's 64 characters. */
export function newClientMessageId(random: () => number = Math.random): string {
  return `m${Date.now().toString(36)}-${Math.floor(random() * 2 ** 32).toString(36)}`;
}

/**
 * The id of my newest message the other member has read, or null. From the history (isRead) and from live read
 * receipts (lastReadMessageId: everything up to it is read).
 */
export function lastSeenMessageId(messages: readonly ChatMessage[], myUserId: number, receiptUpTo: number | null): number | null {
  let seen: number | null = null;
  for (const message of messages) {
    if (message.senderId !== myUserId) continue;
    if (message.isRead === true || (receiptUpTo !== null && message.id <= receiptUpTo)) seen = message.id;
  }
  return seen;
}
