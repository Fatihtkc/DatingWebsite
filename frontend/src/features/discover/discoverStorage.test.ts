import { afterEach, describe, expect, it } from 'vitest';
import { DEFAULT_SEARCH, loadSearch, saveSearch } from './discoverStorage';
import { NO_FILTERS } from './filters';

describe('discover search settings', () => {
  afterEach(() => window.localStorage.clear());

  it('come back for the same member only', () => {
    const search = { distanceKm: 12, filters: { ...NO_FILTERS, minAge: '25', gender: 'FEMALE' } };
    saveSearch(7, search);

    expect(loadSearch(7)).toEqual(search);
    expect(loadSearch(8)).toEqual(DEFAULT_SEARCH);
  });

  it('fall back to the defaults when nothing usable is stored', () => {
    expect(loadSearch(7)).toEqual(DEFAULT_SEARCH);
    window.localStorage.setItem('soulm.discover.search', '{"userId":7,"distanceKm":900}');
    expect(loadSearch(7)).toEqual(DEFAULT_SEARCH);
    window.localStorage.setItem('soulm.discover.search', 'not json');
    expect(loadSearch(7)).toEqual(DEFAULT_SEARCH);
  });
});
