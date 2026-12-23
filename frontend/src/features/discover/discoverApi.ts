import { http } from '@/api/axiosInstance';
import type { Page } from '@/types/api';
import type { NearbyUser } from '@/types/social';
import type { NearbyFilterParams } from './filters';

export const MIN_DISTANCE_KM = 1;
export const MAX_DISTANCE_KM = 100; // the endpoint accepts whole km from 1 to 100 (@Min/@Max on an int)

export interface NearbyQuery {
  distanceKm: number;
  page: number;
  size?: number;
  /** F10: already-valid filter values (filterParams). */
  filters?: NearbyFilterParams;
}

/** Query parameters for the nearby endpoint. Never coordinates: the server searches from the stored location. */
export function nearbyParams(query: NearbyQuery): { distanceKm: number; page: number; size: number } & NearbyFilterParams {
  const distanceKm = Math.min(MAX_DISTANCE_KM, Math.max(MIN_DISTANCE_KM, Math.round(query.distanceKm)));
  return { distanceKm, page: query.page, size: query.size ?? 20, ...query.filters };
}

/**
 * GET /api/users/nearby?distanceKm=&page=&size=. The centre is the caller's stored location (set at signup
 * and by PUT /api/users/me/location); lat/lon parameters are not accepted. `distanceKm` must be a whole
 * number (a fraction answers 400). Each `distance` in the result is whole km, rounded up, at least 1.
 * Excludes the caller, unapproved, banned and deleted users, blocks in either direction and (F10) everyone the
 * caller already liked, ordered by that distance, then id; a client sort is ignored. Optional filters (F10):
 * minAge/maxAge (completed years 18..120, min <= max: 400 VALIDATION_FAILED otherwise), gender and
 * relationshipType (enum names; anything else 400 INVALID_REQUEST). Each entry carries its approved images.
 */
export async function getNearbyUsers(query: NearbyQuery, signal?: AbortSignal): Promise<Page<NearbyUser>> {
  const { data } = await http.get<Page<NearbyUser>>('/api/users/nearby', { params: nearbyParams(query), signal });
  return data;
}
