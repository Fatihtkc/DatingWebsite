import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * The value, `delayMs` after its content last changed. `keyOf` names the content (the default is `String`), so a
 * new object with the same content neither restarts the wait nor produces a new value, and re-renders while waiting
 * do not restart it either. `flush()` applies the latest value at once (for example when a slider is released).
 * A pending update is dropped when the component unmounts.
 */
export function useDebouncedValue<T>(
  value: T,
  delayMs: number,
  keyOf: (value: T) => string = String,
): [debounced: T, flush: () => void] {
  const [debounced, setDebounced] = useState(value);
  const latest = useRef(value);
  latest.current = value;
  const keyOfRef = useRef(keyOf);
  keyOfRef.current = keyOf;

  const flush = useCallback(() => {
    setDebounced((current) => (keyOfRef.current(current) === keyOfRef.current(latest.current) ? current : latest.current));
  }, []);

  const pendingKey = keyOf(value);
  const appliedKey = keyOf(debounced);
  useEffect(() => {
    if (pendingKey === appliedKey) return undefined;
    const id = window.setTimeout(flush, delayMs);
    return () => window.clearTimeout(id);
  }, [pendingKey, appliedKey, delayMs, flush]);

  return [debounced, flush];
}
