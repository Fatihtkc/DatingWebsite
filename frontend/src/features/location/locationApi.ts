import { http } from '@/api/axiosInstance';
import type { Coordinates } from '@/hooks/useGeolocation';

/**
 * PUT /api/users/me/location {latitude, longitude} → 204. The only way to change the stored location after
 * signup (the profile update no longer accepts coordinates). USER only, validated (-90..90, -180..180),
 * stored rounded to 3 decimals, never returned by any endpoint. Limited to 10 per hour per account: the
 * 11th answers 429 (RATE_LIMITED).
 */
export async function updateMyLocation(coords: Coordinates, signal?: AbortSignal): Promise<void> {
  await http.put('/api/users/me/location', { latitude: coords.latitude, longitude: coords.longitude }, { signal });
}
