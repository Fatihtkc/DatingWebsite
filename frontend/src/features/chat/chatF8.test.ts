import { describe, expect, it } from 'vitest';
import type { ChatMessage } from '@/types/social';
import { parseChatError, parseConversationFrame } from './chatSocket';
import { failPending, lastSeenMessageId, mergeMessages, newClientMessageId, settlePending, type PendingMessage } from './messageState';

const msg = (id: number, senderId: number, content: string, extra: Partial<ChatMessage> = {}): ChatMessage => ({
  id,
  conversationId: 5,
  senderId,
  content,
  sentAt: '2026-11-25T10:00:00',
  isImage: false,
  isRead: false,
  ...extra,
});
const pending = (tempId: string, content: string, afterId = 0): PendingMessage => ({ tempId, content, createdAt: 0, afterId, status: 'sending' });

describe('frames (F8)', () => {
  it('reads a read receipt for this conversation only', () => {
    const body = JSON.stringify({ type: 'READ', conversationId: 5, readerId: 2, lastReadMessageId: 40 });
    expect(parseConversationFrame(body, 5)).toEqual({ kind: 'read', receipt: { readerId: 2, lastReadMessageId: 40 } });
    expect(parseConversationFrame(body, 6)).toBeNull();
  });

  it('keeps the client id of a live message', () => {
    expect(parseConversationFrame(JSON.stringify(msg(1, 2, 'hi', { clientMessageId: 'c1' })), 5)).toEqual({ kind: 'message', message: msg(1, 2, 'hi', { clientMessageId: 'c1' }) });
  });

  it('reads a send error and nothing else from the error queue', () => {
    expect(parseChatError(JSON.stringify({ code: 'NOT_MATCHED', message: 'read-only', clientMessageId: 'c1' }))).toEqual({ code: 'NOT_MATCHED', message: 'read-only', clientMessageId: 'c1' });
    expect(parseChatError(JSON.stringify({ code: 'INTERNAL_ERROR', message: 'x', clientMessageId: null }))?.clientMessageId).toBeNull();
    expect(parseChatError('not json')).toBeNull();
    expect(parseChatError(JSON.stringify({ message: 'no code' }))).toBeNull();
  });
});

describe('pending messages (F8)', () => {
  it('settles by client id first, so two identical texts settle the right one', () => {
    const settled = settlePending([pending('a', 'hi'), pending('b', 'hi')], [msg(10, 1, 'hi', { clientMessageId: 'b' })], 1);
    expect(settled.map((item) => item.tempId)).toEqual(['a']);
  });

  it("never settles on another member's message with my client id", () => {
    expect(settlePending([pending('a', 'hi')], [msg(10, 2, 'hi', { clientMessageId: 'a' })], 1)).toHaveLength(1);
  });

  it('still settles an echo without a client id (history after a reconnect) by its text', () => {
    expect(settlePending([pending('a', 'hi', 3)], [msg(4, 1, 'hi')], 1)).toEqual([]);
  });

  it('fails exactly the refused message, with its reason, and only while it is still sending', () => {
    const list = [pending('a', 'one'), pending('b', 'two')];
    const failed = failPending(list, 'b', 'read-only');
    expect(failed.map((item) => [item.tempId, item.status, item.reason])).toEqual([
      ['a', 'sending', undefined],
      ['b', 'failed', 'read-only'],
    ]);
    expect(failPending(failed, 'b', 'again')).toBe(failed);
    expect(failPending(list, 'zzz', 'x')).toBe(list);
  });

  it('makes client ids the server accepts', () => {
    const ids = new Set(Array.from({ length: 50 }, () => newClientMessageId()));
    expect(ids.size).toBe(50);
    for (const id of ids) expect(id).toMatch(/^[A-Za-z0-9_-]{1,64}$/);
  });

  it('keeps the live client id when the history copy of the same message arrives', () => {
    const merged = mergeMessages([msg(1, 1, 'hi', { clientMessageId: 'a' })], [msg(1, 1, 'hi')]);
    expect(merged[0]?.clientMessageId).toBe('a');
  });
});

describe('lastSeenMessageId (F8)', () => {
  const list = [msg(1, 1, 'mine', { isRead: true }), msg(2, 2, 'theirs'), msg(3, 1, 'mine again'), msg(4, 1, 'newest')];

  it('is my newest message marked read in the history', () => {
    expect(lastSeenMessageId(list, 1, null)).toBe(1);
  });

  it('moves up with a live receipt', () => {
    expect(lastSeenMessageId(list, 1, 3)).toBe(3);
    expect(lastSeenMessageId(list, 1, 4)).toBe(4);
  });

  it('is null when nothing of mine was read', () => {
    expect(lastSeenMessageId([msg(1, 1, 'mine')], 1, null)).toBeNull();
  });
});
