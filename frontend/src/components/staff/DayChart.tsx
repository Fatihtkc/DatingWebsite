import { useState, type PointerEvent } from 'react';
import { niceCeiling } from '@/features/staff/reportFormat';
import { locale, t } from '@/i18n';

interface DayChartProps {
  title: string;
  days: { date: string; value: number }[];
}

/** "Mon, 4 Jan". The time keeps the date from being read as UTC midnight. */
function day(date: string): string {
  return new Intl.DateTimeFormat(locale(), { weekday: 'short', day: 'numeric', month: 'short' }).format(new Date(`${date}T00:00:00`));
}

/**
 * One measure per day as bars. Pointing anywhere in a day's column shows its number; the page's table carries the same
 * numbers for keyboards and screen readers, so the drawing itself is hidden from them.
 */
export function DayChart({ title, days }: DayChartProps) {
  const [active, setActive] = useState<number | null>(null);
  const top = niceCeiling(Math.max(...days.map((entry) => entry.value)));
  const shown = active === null ? null : days[active];

  function point(event: PointerEvent<HTMLDivElement>) {
    const box = event.currentTarget.getBoundingClientRect();
    setActive(Math.min(days.length - 1, Math.max(0, Math.floor(((event.clientX - box.left) / box.width) * days.length))));
  }

  return (
    <figure className="day-chart">
      <figcaption className="day-chart__title">{t('{title} per day', { title })}</figcaption>
      <div className="day-chart__plot" aria-hidden="true">
        <span className="day-chart__top">{top.toLocaleString(locale())}</span>
        <div className="day-chart__bars" onPointerMove={point} onPointerDown={point} onPointerLeave={() => setActive(null)}>
          {days.map((entry, index) => (
            <span key={entry.date} className={index === active ? 'day-chart__bar is-active' : 'day-chart__bar'} style={{ height: `${(entry.value / top) * 100}%` }} />
          ))}
          {shown && active !== null && (
            <span className="day-chart__tip" style={{ left: `${Math.min(85, Math.max(15, ((active + 0.5) / days.length) * 100))}%` }}>
              <strong>{shown.value.toLocaleString(locale())}</strong> {day(shown.date)}
            </span>
          )}
        </div>
        <div className="day-chart__ends">
          <span>{day(days[0]!.date)}</span>
          <span>{day(days[days.length - 1]!.date)}</span>
        </div>
      </div>
    </figure>
  );
}
