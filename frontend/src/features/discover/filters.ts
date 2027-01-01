import type { NearbyUser } from '@/types/social';

/**
 * Discover filters as the form holds them ('' for "any"). Since F10 the server applies them in the nearby query
 * (GET /api/users/nearby?minAge&maxAge&gender&relationshipType), so paging and "no one left" are right; the
 * browser only turns them into valid parameters.
 */
export interface DiscoverFilters {
  minAge: string;
  maxAge: string;
  gender: string;
  relationshipType: string;
}

export const NO_FILTERS: DiscoverFilters = { minAge: '', maxAge: '', gender: '', relationshipType: '' };

/** The server accepts completed years from 18 to 120 (NearbyFilter.MIN_AGE / MAX_AGE). */
export const MIN_AGE = 18;
export const MAX_AGE = 120;

export interface NearbyFilterParams {
  minAge?: number;
  maxAge?: number;
  gender?: string;
  relationshipType?: string;
}

export function hasActiveFilters(filters: DiscoverFilters): boolean {
  return Object.values(filters).some((value) => value.trim() !== '');
}

function toAge(raw: string): number | null {
  const trimmed = raw.trim();
  if (trimmed === '') return null;
  const value = Number(trimmed);
  return Number.isInteger(value) && value >= MIN_AGE && value <= MAX_AGE ? value : null;
}

/** Why the age fields cannot be used as typed, or null. Shown next to the fields; those ages are then not sent. */
export function ageProblem(filters: DiscoverFilters): string | null {
  const min = filters.minAge.trim();
  const max = filters.maxAge.trim();
  if ((min !== '' && toAge(min) === null) || (max !== '' && toAge(max) === null)) return `Ages from ${MIN_AGE} to ${MAX_AGE}, in whole years.`;
  const minAge = toAge(min);
  const maxAge = toAge(max);
  if (minAge !== null && maxAge !== null && minAge > maxAge) return 'The youngest age is above the oldest.';
  return null;
}

/** Only valid values become parameters: the server would answer 400 for anything else. */
export function filterParams(filters: DiscoverFilters): NearbyFilterParams {
  const params: NearbyFilterParams = {};
  if (ageProblem(filters) === null) {
    const minAge = toAge(filters.minAge);
    const maxAge = toAge(filters.maxAge);
    if (minAge !== null) params.minAge = minAge;
    if (maxAge !== null) params.maxAge = maxAge;
  }
  if (filters.gender !== '') params.gender = filters.gender;
  if (filters.relationshipType !== '') params.relationshipType = filters.relationshipType;
  return params;
}

/** Distance and filters as one search: what the nearby query is keyed on. */
export interface DiscoverSearch {
  distanceKm: number;
  filters: DiscoverFilters;
}

/**
 * What the server would be asked for this search: whole km and only valid filter values. Two searches with the same
 * key give the same request, so a slider moved away and back, or an age typed into an invalid state, sends nothing new.
 */
export function searchKey(search: DiscoverSearch): string {
  return JSON.stringify([Math.round(search.distanceKm), filterParams(search.filters)]);
}

/** People still to show: not already liked or passed this session, no duplicates (pages can overlap). */
export function buildQueue(users: readonly NearbyUser[], seen: ReadonlySet<number>): NearbyUser[] {
  const ids = new Set<number>();
  const queue: NearbyUser[] = [];
  for (const user of users) {
    if (seen.has(user.id) || ids.has(user.id)) continue;
    ids.add(user.id);
    queue.push(user);
  }
  return queue;
}
