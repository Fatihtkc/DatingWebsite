import { describe, expect, it } from 'vitest';
import { change, duration, niceCeiling } from './reportFormat';

describe('report texts', () => {
  it('compares with the period before', () => {
    expect(change(12, 10)).toBe('20% more than before');
    expect(change(5, 10)).toBe('50% fewer than before');
    expect(change(10, 10)).toBe('the same as before');
    expect(change(3, 0)).toBeNull();
  });

  it('writes waiting times in a sensible unit', () => {
    expect([1, 59, 60, 47 * 60, 72 * 60].map(duration)).toEqual(['1 minute', '59 minutes', '1 hour', '47 hours', '3 days']);
  });

  it('rounds an axis up', () => {
    expect([0, 1, 3, 10, 12, 480, 501].map(niceCeiling)).toEqual([1, 1, 5, 10, 20, 500, 1000]);
  });
});
