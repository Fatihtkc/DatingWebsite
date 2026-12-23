import { describe, expect, it } from 'vitest';
import type { ChatMessage } from '@/types/social';
import { groupPositions, showsTime } from './messageGroups';

let nextId = 1;
function message(senderId: number, sentAt: string): ChatMessage {
  return { id: nextId++, conversationId: 1, senderId, content: 'x', sentAt, isImage: false, isRead: false };
}

describe('groupPositions', () => {
  it('returns nothing for no messages', () => {
    expect(groupPositions([])).toEqual([]);
  });

  it('marks a lone message as single', () => {
    expect(groupPositions([message(1, '2026-12-20T10:00:00')])).toEqual(['single']);
  });

  it('groups consecutive messages from one sender within five minutes', () => {
    const run = [message(1, '2026-12-20T10:00:00'), message(1, '2026-12-20T10:01:00'), message(1, '2026-12-20T10:04:59')];
    expect(groupPositions(run)).toEqual(['first', 'middle', 'last']);
  });

  it('starts a new group when the sender changes', () => {
    const run = [message(1, '2026-12-20T10:00:00'), message(2, '2026-12-20T10:00:30'), message(2, '2026-12-20T10:01:00')];
    expect(groupPositions(run)).toEqual(['single', 'first', 'last']);
  });

  it('starts a new group after a gap of five minutes or more', () => {
    const run = [message(1, '2026-12-20T10:00:00'), message(1, '2026-12-20T10:05:00')];
    expect(groupPositions(run)).toEqual(['single', 'single']);
  });

  it('never joins a message whose time cannot be read', () => {
    const run = [message(1, '2026-12-20T10:00:00'), message(1, 'not a date'), message(1, '2026-12-20T10:00:10')];
    expect(groupPositions(run)).toEqual(['single', 'single', 'single']);
  });

  it('never joins messages whose times go backwards', () => {
    expect(groupPositions([message(1, '2026-12-20T10:02:00'), message(1, '2026-12-20T10:01:00')])).toEqual(['single', 'single']);
  });
});

describe('showsTime', () => {
  it('shows the time under the last and lone messages only', () => {
    expect(['single', 'first', 'middle', 'last'].map((position) => showsTime(position as never))).toEqual([true, false, false, true]);
  });
});
