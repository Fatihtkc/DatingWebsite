import { describe, expect, it } from 'vitest';
import { nearbyParams } from './discoverApi';

describe('nearbyParams', () => {
  it('sends only a whole-km radius and paging, never coordinates', () => {
    const params = nearbyParams({ distanceKm: 25, page: 2 });
    expect(params).toEqual({ distanceKm: 25, page: 2, size: 20 });
    expect(params).not.toHaveProperty('lat');
    expect(params).not.toHaveProperty('lon');
  });

  it('adds the filters the server applies (F10)', () => {
    expect(nearbyParams({ distanceKm: 10, page: 0, filters: { minAge: 25, gender: 'FEMALE' } })).toEqual({
      distanceKm: 10,
      page: 0,
      size: 20,
      minAge: 25,
      gender: 'FEMALE',
    });
  });

  it('rounds and clamps the radius to the 1..100 whole numbers the server accepts', () => {
    expect(nearbyParams({ distanceKm: 2.6, page: 0 }).distanceKm).toBe(3);
    expect(nearbyParams({ distanceKm: 0.2, page: 0 }).distanceKm).toBe(1);
    expect(nearbyParams({ distanceKm: 250, page: 0, size: 10 })).toEqual({ distanceKm: 100, page: 0, size: 10 });
  });
});
