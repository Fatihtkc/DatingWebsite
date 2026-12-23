import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { nextPageParam } from '@/utils/format';
import { getUnreadMessageCount, listConversations } from './messagesApi';

const POLL_MS = 60_000;

/**
 * F8: the member's conversations (GET /api/conversations), most recently active first. Key ['conversations', 'list'];
 * everything that changes read state or adds a message invalidates ['conversations'].
 */
export function useConversationsQuery() {
  return useInfiniteQuery({
    queryKey: ['conversations', 'list'],
    queryFn: ({ pageParam, signal }) => listConversations({ page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
    refetchInterval: POLL_MS, // new messages in conversations that are not open have no live channel here
  });
}

/** F8: unread messages over every conversation (the Messages badge), polled once a minute like the bell. */
export function useUnreadMessageCount() {
  return useQuery({
    queryKey: ['conversations', 'unread'],
    queryFn: ({ signal }) => getUnreadMessageCount(signal),
    refetchInterval: POLL_MS,
  });
}
