import { useMutation, useQueryClient } from '@tanstack/react-query';
import { blockUser } from './blocksApi';

/** Blocking removes the match, both likes and the conversation (Phase 9), so everything that lists people is refreshed. */
export function useBlockUser() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (userId: number) => blockUser(userId),
    onSuccess: (_data, userId) => {
      queryClient.removeQueries({ queryKey: ['user', userId] });
      for (const key of ['matches', 'likes', 'discover', 'blocks', 'conversation', 'messages']) {
        void queryClient.invalidateQueries({ queryKey: [key] });
      }
    },
  });
}
