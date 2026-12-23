import { describe, expect, it } from 'vitest';
import type { ChatMessage } from '@/types/social';
import { parseConversationFrame } from './chatSocket';
import { mergeMessages } from './messageState';

const msg = (id: number, content: string, extra: Partial<ChatMessage> = {}): ChatMessage => ({
  id, conversationId: 77, senderId: 5, content, sentAt: '2026-12-22T10:00:00', isImage: false, isRead: false, ...extra,
});

/** V15: copies of one message arrive in any order (live frames, history pages); the newest state must win. */
describe('mergeMessages with edits and deletes', () => {
  it('never lets an older copy replace a newer one, whatever the order', () => {
    const original = msg(1, 'a');
    const edited = msg(1, 'b', { editedAt: '2026-12-22T10:01:00' });
    const editedAgain = msg(1, 'c', { editedAt: '2026-12-22T10:02:00' });
    const deleted = msg(1, '', { deleted: true });

    expect(mergeMessages([edited], [original])[0]?.content).toBe('b');
    expect(mergeMessages([original], [edited])[0]?.content).toBe('b');
    expect(mergeMessages([editedAgain], [edited])[0]?.content).toBe('c');
    expect(mergeMessages([deleted], [editedAgain, original])[0]?.deleted).toBe(true);
    expect(mergeMessages([original, edited], [deleted])[0]?.deleted).toBe(true);
  });
});

describe('parseConversationFrame (V15)', () => {
  it('reads an edit or a delete as the message in its new state, for this conversation only', () => {
    const edited = msg(3, 'new', { editedAt: '2026-12-22T10:01:00' });
    expect(parseConversationFrame(JSON.stringify({ type: 'MESSAGE_UPDATED', conversationId: 77, message: edited }), 77)).toEqual({ kind: 'message', message: edited });
    const deleted = msg(3, '', { deleted: true });
    expect(parseConversationFrame(JSON.stringify({ type: 'MESSAGE_DELETED', conversationId: 77, messageId: 3, message: deleted }), 77)).toEqual({ kind: 'message', message: deleted });
    expect(parseConversationFrame(JSON.stringify({ type: 'MESSAGE_DELETED', conversationId: 99, messageId: 3, message: deleted }), 77)).toBeNull();
  });
});
