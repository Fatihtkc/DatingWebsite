import { plural, t } from '@/i18n';

/** "12% more than before", "the same as before"; null when there is nothing to compare with. */
export function change(current: number, previous: number): string | null {
  if (previous === 0) return null;
  const percent = Math.round(((current - previous) / previous) * 100);
  if (percent === 0) return t('the same as before');
  return percent > 0 ? t('{percent}% more than before', { percent }) : t('{percent}% fewer than before', { percent: -percent });
}

/** A waiting time in its largest sensible unit. */
export function duration(minutes: number): string {
  if (minutes < 60) return plural(minutes, '{count} minute', '{count} minutes');
  if (minutes < 48 * 60) return plural(Math.round(minutes / 60), '{count} hour', '{count} hours');
  return plural(Math.round(minutes / 1440), '{count} day', '{count} days');
}

/** The smallest 1, 2 or 5 times a power of ten that is not below `value`: the top of an axis. */
export function niceCeiling(value: number): number {
  if (value <= 1) return 1;
  const power = 10 ** Math.floor(Math.log10(value));
  return [1, 2, 5, 10].map((step) => step * power).find((top) => top >= value)!;
}
