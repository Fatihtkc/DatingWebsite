import { http } from '@/api/axiosInstance';
import type { NearbyUser } from '@/types/social';
import type { NearbyFilterParams } from './filters';

export const MIN_DISTANCE_KM = 1;
export const MAX_DISTANCE_KM = 100; // the endpoint accepts whole km from 1 to 100 (@Min/@Max on an int)
/** How many people one request asks for. Fewer in the answer means there is nobody else. */
export const BATCH_SIZE = 20;

export interface DiscoverQuery {
  distanceKm: number;
  /** Already-valid filter values (filterParams). */
  filters?: NearbyFilterParams;
}

/** Never coordinates: the server searches from the stored location. */
export function discoverParams(query: DiscoverQuery): { distanceKm: number; limit: number } & NearbyFilterParams {
  const distanceKm = Math.min(MAX_DISTANCE_KM, Math.max(MIN_DISTANCE_KM, Math.round(query.distanceKm)));
  return { distanceKm, limit: BATCH_SIZE, ...query.filters };
}

/**
 * GET /api/discover?distanceKm=&limit= and the filters: the best next people, best first, in the order the server
 * recommends. There are no pages: people who were liked, or passed on in the last 30 days, are left out, so asking
 * again gives the next ones. `distanceKm` must be a whole number (a fraction answers 400); each `distance` in the
 * result is whole km, rounded up, at least 1. Optional filters: minAge/maxAge (completed years 18..120, min <= max:
 * 400 VALIDATION_FAILED otherwise), gender and relationshipType (enum names). Each entry carries its approved images.
 */
export async function getRecommendations(query: DiscoverQuery, signal?: AbortSignal): Promise<NearbyUser[]> {
  const { data } = await http.get<NearbyUser[]>('/api/discover', { params: discoverParams(query), signal });
  return data;
}

/** POST /api/discover/{userId}/pass: 204; hides the person for 30 days. 404 when they are not available any more. */
export async function passUser(userId: number): Promise<void> {
  await http.post(`/api/discover/${userId}/pass`);
}

/** DELETE /api/discover/{userId}/pass: 204, also when there was no pass. */
export async function undoPass(userId: number): Promise<void> {
  await http.delete(`/api/discover/${userId}/pass`);
}
