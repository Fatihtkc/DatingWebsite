/** "12% more than before", "the same as before"; null when there is nothing to compare with. */
export function change(current: number, previous: number): string | null {
  if (previous === 0) return null;
  const percent = Math.round(((current - previous) / previous) * 100);
  return percent === 0 ? 'the same as before' : `${Math.abs(percent)}% ${percent > 0 ? 'more' : 'fewer'} than before`;
}

/** A waiting time in its largest sensible unit. */
export function duration(minutes: number): string {
  const [value, unit] = minutes < 60 ? [minutes, 'minute'] : minutes < 48 * 60 ? [Math.round(minutes / 60), 'hour'] : [Math.round(minutes / 1440), 'day'];
  return `${value} ${unit}${value === 1 ? '' : 's'}`;
}

/** The smallest 1, 2 or 5 times a power of ten that is not below `value`: the top of an axis. */
export function niceCeiling(value: number): number {
  if (value <= 1) return 1;
  const power = 10 ** Math.floor(Math.log10(value));
  return [1, 2, 5, 10].map((step) => step * power).find((top) => top >= value)!;
}
