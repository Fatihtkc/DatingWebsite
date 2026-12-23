import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useDebouncedValue } from './useDebouncedValue';

describe('useDebouncedValue', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('gives the last value once it has been still for the delay', () => {
    const { result, rerender } = renderHook(({ value }) => useDebouncedValue(value, 400), { initialProps: { value: 10 } });
    for (const value of [11, 12, 13, 14]) {
      rerender({ value });
      act(() => void vi.advanceTimersByTime(100));
    }
    expect(result.current[0]).toBe(10);

    act(() => void vi.advanceTimersByTime(400));
    expect(result.current[0]).toBe(14);
  });

  it('flush applies the latest value at once', () => {
    const { result, rerender } = renderHook(({ value }) => useDebouncedValue(value, 400), { initialProps: { value: 1 } });
    rerender({ value: 7 });
    act(() => result.current[1]());
    expect(result.current[0]).toBe(7);
  });

  it('keeps the same value for the same content, and re-renders do not restart the wait', () => {
    const keyOf = (value: { km: number }) => String(value.km);
    const first = { km: 5 };
    const { result, rerender } = renderHook(({ value }) => useDebouncedValue(value, 400, keyOf), { initialProps: { value: first } });
    rerender({ value: { km: 5 } });
    act(() => void vi.advanceTimersByTime(1000));
    expect(result.current[0]).toBe(first);

    rerender({ value: { km: 9 } });
    act(() => void vi.advanceTimersByTime(300));
    rerender({ value: { km: 9 } }); // same content, new object
    act(() => void vi.advanceTimersByTime(100));
    expect(result.current[0]).toEqual({ km: 9 });
  });

  it('drops a pending update on unmount', () => {
    const clear = vi.spyOn(window, 'clearTimeout');
    const { rerender, unmount } = renderHook(({ value }) => useDebouncedValue(value, 400), { initialProps: { value: 1 } });
    rerender({ value: 2 });
    unmount();
    expect(clear).toHaveBeenCalled();
    expect(vi.getTimerCount()).toBe(0);
  });
});
