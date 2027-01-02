import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { DayChart } from '@/components/staff/DayChart';
import { change, duration } from '@/features/staff/reportFormat';
import { getActivityReport, getTeamReport, type ActivityCounts, type QueueType } from '@/features/staff/reportsApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { cx } from '@/utils/cx';
import { formatDate } from '@/utils/format';

const PERIODS = [7, 30, 90] as const;

const MEASURES: readonly { key: keyof ActivityCounts; title: string }[] = [
  { key: 'signUps', title: 'New members' },
  { key: 'likes', title: 'Likes' },
  { key: 'matches', title: 'Matches' },
  { key: 'messages', title: 'Messages' },
];

const QUEUES: Record<QueueType, string> = {
  MEMBERS: 'New members',
  PHOTOS: 'Photos',
  VERIFICATIONS: 'Profile verifications',
  COMPLAINTS: 'Complaints',
  APPEALS: 'Ban appeals',
};

/** What members do and how the moderators keep up, over a period the manager chooses. */
export function ReportsPage() {
  usePageTitle('Reports');
  const [days, setDays] = useState<number>(30);

  return (
    <div className="container page">
      <h1 className="page__title">Reports</h1>
      <div className="segmented" role="group" aria-label="Period">
        {PERIODS.map((period) => (
          <button
            key={period}
            type="button"
            className={cx('segmented__option', days === period && 'is-active')}
            aria-pressed={days === period}
            onClick={() => setDays(period)}
          >
            {period} days
          </button>
        ))}
      </div>
      <Activity days={days} />
      <Team days={days} />
    </div>
  );
}

function Activity({ days }: { days: number }) {
  const report = useQuery({
    queryKey: ['staff', 'activity', days],
    queryFn: ({ signal }) => getActivityReport(days, signal),
    placeholderData: keepPreviousData,
  });

  return (
    <section className="report" aria-labelledby="activity-heading">
      <h2 id="activity-heading" className="profile__heading">
        What members do
      </h2>
      {report.isPending ? (
        <LoadingState label="Loading the activity report" />
      ) : report.isError ? (
        <ErrorState error={report.error} onRetry={() => void report.refetch()} fallback="We couldn't load the activity report." />
      ) : (
        <>
          <dl className="tiles">
            <div className="tile">
              <dt>Active members</dt>
              <dd className="tile__value">{report.data.activeMembers.toLocaleString()}</dd>
              <dd className="tile__note">used SoulM in these {report.data.days} days</dd>
            </div>
            {MEASURES.map(({ key, title }) => (
              <div key={key} className="tile">
                <dt>{title}</dt>
                <dd className="tile__value">{report.data.current[key].toLocaleString()}</dd>
                <dd className="tile__note">{change(report.data.current[key], report.data.previous[key]) ?? 'none in the period before'}</dd>
              </div>
            ))}
          </dl>
          <div className="day-charts">
            {MEASURES.map(({ key, title }) => (
              <DayChart key={key} title={title} days={report.data.daily.map((entry) => ({ date: entry.date, value: entry[key] }))} />
            ))}
          </div>
          <p className="form-note">
            Likes taken back, ended matches and deleted conversations are not counted. New members are counted since this report exists; earlier sign-ups have no
            recorded date.
          </p>
          <details className="report__table">
            <summary>Show the numbers as a table</summary>
            <div className="table-scroll" tabIndex={0} role="region" aria-label="Numbers per day">
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">Day</th>
                    {MEASURES.map(({ key, title }) => (
                      <th key={key} scope="col">
                        {title}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {[...report.data.daily].reverse().map((entry) => (
                    <tr key={entry.date}>
                      <th scope="row">{formatDate(`${entry.date}T00:00:00`)}</th>
                      {MEASURES.map(({ key }) => (
                        <td key={key}>{entry[key].toLocaleString()}</td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </details>
        </>
      )}
    </section>
  );
}

function Team({ days }: { days: number }) {
  const report = useQuery({
    queryKey: ['staff', 'team', days],
    queryFn: ({ signal }) => getTeamReport(days, signal),
    placeholderData: keepPreviousData,
  });

  return (
    <section className="report" aria-labelledby="team-heading">
      <h2 id="team-heading" className="profile__heading">
        How moderation keeps up
      </h2>
      {report.isPending ? (
        <LoadingState label="Loading the moderation report" />
      ) : report.isError ? (
        <ErrorState error={report.error} onRetry={() => void report.refetch()} fallback="We couldn't load the moderation report." />
      ) : (
        <>
          <div className="table-scroll" tabIndex={0} role="region" aria-label="Queues">
            <table className="table">
              <thead>
                <tr>
                  <th scope="col">Queue</th>
                  <th scope="col">Waiting now</th>
                  <th scope="col">Oldest since</th>
                  <th scope="col">Usual time to a decision</th>
                </tr>
              </thead>
              <tbody>
                {report.data.queues.map((queue) => (
                  <tr key={queue.type}>
                    <th scope="row">{QUEUES[queue.type]}</th>
                    <td>{queue.waiting.toLocaleString()}</td>
                    <td>{formatDate(queue.oldestSince) || '\u2013'}</td>
                    <td>{queue.medianMinutes === null ? '\u2013' : duration(queue.medianMinutes)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <h3 className="report__subheading">Decisions in the last {report.data.days} days</h3>
          {report.data.staff.length === 0 ? (
            <p>Nobody has decided anything in this period.</p>
          ) : (
            <div className="table-scroll" tabIndex={0} role="region" aria-label="Decisions per person">
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">Who</th>
                    <th scope="col">Members</th>
                    <th scope="col">Photos</th>
                    <th scope="col">Verifications</th>
                    <th scope="col">Complaints</th>
                    <th scope="col">Ban appeals</th>
                    <th scope="col">Total</th>
                  </tr>
                </thead>
                <tbody>
                  {report.data.staff.map((person) => (
                    <tr key={`${person.type}-${person.id}`}>
                      <th scope="row">
                        {person.name ?? 'Removed account'} ({person.type === 'MANAGER' ? 'manager' : 'moderator'} #{person.id})
                      </th>
                      <td>{person.members}</td>
                      <td>{person.photos}</td>
                      <td>{person.verifications}</td>
                      <td>{person.complaints}</td>
                      <td>{person.appeals}</td>
                      <td>{person.total}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </>
      )}
    </section>
  );
}
