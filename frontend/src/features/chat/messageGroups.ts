import type { ChatMessage } from '@/types/social';

/** Where a message sits in a run of messages from one sender. Presentation only: nothing is merged or hidden. */
export type GroupPosition = 'single' | 'first' | 'middle' | 'last';

/** Messages from one sender less than this far apart read as one burst. */
export const GROUP_GAP_MS = 5 * 60 * 1000;

function joins(previous: ChatMessage | undefined, current: ChatMessage, gapMs: number): boolean {
  if (!previous || previous.senderId !== current.senderId) return false;
  const before = Date.parse(previous.sentAt);
  const after = Date.parse(current.sentAt);
  // An unreadable time never joins a group, so its own time stays visible.
  if (Number.isNaN(before) || Number.isNaN(after)) return false;
  return after - before >= 0 && after - before < gapMs;
}

/**
 * One position per message, in the order given (oldest first). The chat shows the time once per group, under
 * its last message, and draws the bubbles of a group closer together.
 */
export function groupPositions(messages: readonly ChatMessage[], gapMs = GROUP_GAP_MS): GroupPosition[] {
  return messages.map((message, index) => {
    const withPrevious = joins(messages[index - 1], message, gapMs);
    const next = messages[index + 1];
    const withNext = next !== undefined && joins(message, next, gapMs);
    if (withPrevious && withNext) return 'middle';
    if (withPrevious) return 'last';
    if (withNext) return 'first';
    return 'single';
  });
}

/** The time is shown under the last message of a group (and under a lone message). */
export function showsTime(position: GroupPosition): boolean {
  return position === 'last' || position === 'single';
}
