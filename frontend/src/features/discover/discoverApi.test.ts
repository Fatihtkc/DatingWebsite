import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { discoverParams, passUser, undoPass } from './discoverApi';

describe('discoverParams', () => {
  it('sends only a whole-km radius, a limit and the filters, never coordinates', () => {
    expect(discoverParams({ distanceKm: 25 })).toEqual({ distanceKm: 25, limit: 20 });
    expect(discoverParams({ distanceKm: 10, filters: { minAge: 25, gender: 'FEMALE' } })).toEqual({
      distanceKm: 10,
      limit: 20,
      minAge: 25,
      gender: 'FEMALE',
    });
  });

  it('rounds and clamps the radius to the 1..100 whole numbers the server accepts', () => {
    expect(discoverParams({ distanceKm: 2.6 }).distanceKm).toBe(3);
    expect(discoverParams({ distanceKm: 0.2 }).distanceKm).toBe(1);
    expect(discoverParams({ distanceKm: 250 }).distanceKm).toBe(100);
  });
});

describe('passes', () => {
  afterEach(() => vi.restoreAllMocks());

  it('are sent to the server and can be taken back', async () => {
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: undefined });
    const remove = vi.spyOn(http, 'delete').mockResolvedValue({ data: undefined });

    await passUser(8);
    await undoPass(8);

    expect(post).toHaveBeenCalledWith('/api/discover/8/pass');
    expect(remove).toHaveBeenCalledWith('/api/discover/8/pass');
  });
});
