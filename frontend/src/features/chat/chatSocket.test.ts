import { describe, expect, it } from 'vitest';
import { parseConversationFrame } from './chatSocket';

const message = { id: 1, conversationId: 5, senderId: 2, content: 'hi', sentAt: '2026-11-25T10:00:00', isImage: false, isRead: false };

describe('parseConversationFrame', () => {
  it('reads a chat message', () => {
    expect(parseConversationFrame(JSON.stringify(message), 5)).toEqual({ kind: 'message', message });
  });

  it('reads the deletion notice for this conversation', () => {
    expect(parseConversationFrame(JSON.stringify({ type: 'CONVERSATION_DELETED', conversationId: 5 }), 5)).toEqual({ kind: 'deleted' });
  });

  it('ignores a deletion notice for another conversation', () => {
    expect(parseConversationFrame(JSON.stringify({ type: 'CONVERSATION_DELETED', conversationId: 6 }), 5)).toBeNull();
  });

  it('ignores broken or unknown frames', () => {
    expect(parseConversationFrame('not json', 5)).toBeNull();
    expect(parseConversationFrame(JSON.stringify({ type: 'SOMETHING_ELSE', conversationId: 5 }), 5)).toBeNull();
  });
});
