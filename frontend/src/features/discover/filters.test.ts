import { describe, expect, it } from 'vitest';
import type { NearbyUser } from '@/types/social';
import { ageProblem, buildQueue, filterParams, hasActiveFilters, NO_FILTERS } from './filters';

function user(id: number): NearbyUser {
  return {
    id, username: `u${id}`, firstName: `U${id}`, lastName: null, age: 30, gender: 'FEMALE', height: null, bodyType: null,
    location: null, distance: 3, relationshipType: 'FRIENDSHIP', alcohol: null, smoke: null, diet: null, shorterBio: null, hobbies: null,
    favoriteMusic: null, weekendPlans: null, images: null,
  };
}

describe('filterParams (F10: the server filters)', () => {
  it('sends nothing without filters', () => {
    expect(filterParams(NO_FILTERS)).toEqual({});
  });

  it('sends whole-year ages and the chosen values', () => {
    expect(filterParams({ minAge: ' 25 ', maxAge: '35', gender: 'FEMALE', relationshipType: 'FRIENDSHIP' })).toEqual({
      minAge: 25,
      maxAge: 35,
      gender: 'FEMALE',
      relationshipType: 'FRIENDSHIP',
    });
  });

  it('never sends ages the server would refuse, but keeps the other filters', () => {
    expect(filterParams({ ...NO_FILTERS, minAge: '17', gender: 'MALE' })).toEqual({ gender: 'MALE' });
    expect(filterParams({ ...NO_FILTERS, minAge: '40', maxAge: '30' })).toEqual({});
    expect(filterParams({ ...NO_FILTERS, maxAge: '2.5' })).toEqual({});
  });
});

describe('ageProblem', () => {
  it('explains ages out of range and an upside-down range', () => {
    expect(ageProblem({ ...NO_FILTERS, minAge: '17' })).toMatch(/18 to 120/);
    expect(ageProblem({ ...NO_FILTERS, maxAge: '121' })).toMatch(/18 to 120/);
    expect(ageProblem({ ...NO_FILTERS, minAge: '40', maxAge: '30' })).toMatch(/above the oldest/);
    expect(ageProblem({ ...NO_FILTERS, minAge: '30', maxAge: '30' })).toBeNull();
    expect(ageProblem(NO_FILTERS)).toBeNull();
  });
});

describe('hasActiveFilters', () => {
  it('is false only when every filter is blank', () => {
    expect(hasActiveFilters(NO_FILTERS)).toBe(false);
    expect(hasActiveFilters({ ...NO_FILTERS, gender: 'MALE' })).toBe(true);
  });
});

describe('buildQueue', () => {
  it('drops people already seen this session and duplicates, keeping order', () => {
    const queue = buildQueue([user(1), user(2), user(2), user(3), user(4)], new Set([1, 3]));
    expect(queue.map((u) => u.id)).toEqual([2, 4]);
  });
});
