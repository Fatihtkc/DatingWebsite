import { http } from '@/api/axiosInstance';
import type { Page, PageParams } from '@/types/api';
import type { UserLike } from '@/types/social';

/** Path of the caller's own likes. The server takes the liker from the token; no user id is ever sent. */
export const MY_LIKES_PATH = '/api/likes/mylikes';

/**
 * GET /api/likes/mylikes?page=&size= (USER): the people the caller has liked, as Page<UserLikeDTO>.
 * Until Phase 4 this client called GET /api/likes/{userId}, which the backend no longer serves (root issue F2).
 */
export async function listMyLikes(params: PageParams, signal?: AbortSignal): Promise<Page<UserLike>> {
  const { data } = await http.get<Page<UserLike>>(MY_LIKES_PATH, { params, signal });
  return data;
}

/** POST /api/likes/users/{likedId}/like. 201; 409 CONFLICT when already liked; 403 when blocked. */
export async function likeUser(likedId: number, signal?: AbortSignal): Promise<UserLike> {
  const { data } = await http.post<UserLike>(`/api/likes/users/${likedId}/like`, null, { signal });
  return data;
}

/** DELETE /api/likes/{likeId} (the like's id, not the user's). 204. Since Phase 9 it also ends a match with that person. */
export async function removeLike(likeId: number, signal?: AbortSignal): Promise<void> {
  await http.delete(`/api/likes/${likeId}`, { signal });
}
