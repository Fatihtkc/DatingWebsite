import { z } from 'zod';
import { MAX_DISTANCE_KM, MIN_DISTANCE_KM } from './discoverApi';
import { NO_FILTERS, type DiscoverSearch } from './filters';

/*
 * The search settings (distance, ages, gender, relationship type) live in this browser only: they say how someone
 * likes to search, not who they are, so the profile does not hold them. localStorage rather than a cookie, because
 * the server needs them only as parameters of a search and a cookie would travel with every request. They are kept
 * with the member's id, so another member on the same browser starts with the defaults.
 */
const KEY = 'soulm.discover.search';

export const DEFAULT_SEARCH: DiscoverSearch = { distanceKm: 50, filters: NO_FILTERS };

const storedSchema = z.object({
  userId: z.number(),
  distanceKm: z.number().int().min(MIN_DISTANCE_KM).max(MAX_DISTANCE_KM),
  filters: z.object({ minAge: z.string(), maxAge: z.string(), gender: z.string(), relationshipType: z.string() }),
});

export function loadSearch(userId: number): DiscoverSearch {
  try {
    const stored = storedSchema.safeParse(JSON.parse(window.localStorage.getItem(KEY) ?? 'null'));
    if (stored.success && stored.data.userId === userId) return { distanceKm: stored.data.distanceKm, filters: stored.data.filters };
  } catch {
    // storage unavailable or corrupt: the defaults
  }
  return DEFAULT_SEARCH;
}

export function saveSearch(userId: number, search: DiscoverSearch): void {
  try {
    window.localStorage.setItem(KEY, JSON.stringify({ userId, distanceKm: search.distanceKm, filters: search.filters }));
  } catch {
    // not kept; still works for this visit
  }
}
