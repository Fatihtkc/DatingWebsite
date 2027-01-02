import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { DayChart } from '@/components/staff/DayChart';
import { change, duration } from '@/features/staff/reportFormat';
import { getActivityReport, getTeamReport, type ActivityCounts, type QueueType } from '@/features/staff/reportsApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { locale, t } from '@/i18n';
import { cx } from '@/utils/cx';
import { formatDate } from '@/utils/format';

const PERIODS = [7, 30, 90] as const;

const MEASURES: readonly { key: keyof ActivityCounts; title: string }[] = [
  { key: 'signUps', title: t('New members') },
  { key: 'likes', title: t('Likes') },
  { key: 'matches', title: t('Matches') },
  { key: 'messages', title: t('Messages') },
];

const QUEUES: Record<QueueType, string> = {
  MEMBERS: t('New members'),
  PHOTOS: t('Photos'),
  VERIFICATIONS: t('Profile verifications'),
  COMPLAINTS: t('Complaints'),
  APPEALS: t('Ban appeals'),
};

/** What members do and how the moderators keep up, over a period the manager chooses. */
export function ReportsPage() {
  usePageTitle(t('Reports'));
  const [days, setDays] = useState<number>(30);

  return (
    <div className="container page">
      <h1 className="page__title">{t('Reports')}</h1>
      <div className="segmented" role="group" aria-label={t('Period')}>
        {PERIODS.map((period) => (
          <button
            key={period}
            type="button"
            className={cx('segmented__option', days === period && 'is-active')}
            aria-pressed={days === period}
            onClick={() => setDays(period)}
          >
            {t('{period} days', { period })}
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
        {t('What members do')}
      </h2>
      {report.isPending ? (
        <LoadingState label={t('Loading the activity report')} />
      ) : report.isError ? (
        <ErrorState error={report.error} onRetry={() => void report.refetch()} fallback={t("We couldn't load the activity report.")} />
      ) : (
        <>
          <dl className="tiles">
            <div className="tile">
              <dt>{t('Active members')}</dt>
              <dd className="tile__value">{report.data.activeMembers.toLocaleString(locale())}</dd>
              <dd className="tile__note">{t('used SoulM in these {days} days', { days: report.data.days })}</dd>
            </div>
            {MEASURES.map(({ key, title }) => (
              <div key={key} className="tile">
                <dt>{title}</dt>
                <dd className="tile__value">{report.data.current[key].toLocaleString(locale())}</dd>
                <dd className="tile__note">{change(report.data.current[key], report.data.previous[key]) ?? t('none in the period before')}</dd>
              </div>
            ))}
          </dl>
          <div className="day-charts">
            {MEASURES.map(({ key, title }) => (
              <DayChart key={key} title={title} days={report.data.daily.map((entry) => ({ date: entry.date, value: entry[key] }))} />
            ))}
          </div>
          <p className="form-note">
            {t('Likes taken back, ended matches and deleted conversations are not counted. New members are counted since this report exists; earlier sign-ups have no recorded date.')}
          </p>
          <details className="report__table">
            <summary>{t('Show the numbers as a table')}</summary>
            <div className="table-scroll" tabIndex={0} role="region" aria-label={t('Numbers per day')}>
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">{t('Day')}</th>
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
                        <td key={key}>{entry[key].toLocaleString(locale())}</td>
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
        {t('How moderation keeps up')}
      </h2>
      {report.isPending ? (
        <LoadingState label={t('Loading the moderation report')} />
      ) : report.isError ? (
        <ErrorState error={report.error} onRetry={() => void report.refetch()} fallback={t("We couldn't load the moderation report.")} />
      ) : (
        <>
          <div className="table-scroll" tabIndex={0} role="region" aria-label={t('Queues')}>
            <table className="table">
              <thead>
                <tr>
                  <th scope="col">{t('Queue')}</th>
                  <th scope="col">{t('Waiting now')}</th>
                  <th scope="col">{t('Oldest since')}</th>
                  <th scope="col">{t('Usual time to a decision')}</th>
                </tr>
              </thead>
              <tbody>
                {report.data.queues.map((queue) => (
                  <tr key={queue.type}>
                    <th scope="row">{QUEUES[queue.type]}</th>
                    <td>{queue.waiting.toLocaleString(locale())}</td>
                    <td>{formatDate(queue.oldestSince) || '\u2013'}</td>
                    <td>{queue.medianMinutes === null ? '\u2013' : duration(queue.medianMinutes)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <h3 className="report__subheading">{t('Decisions in the last {days} days', { days: report.data.days })}</h3>
          {report.data.staff.length === 0 ? (
            <p>{t('Nobody has decided anything in this period.')}</p>
          ) : (
            <div className="table-scroll" tabIndex={0} role="region" aria-label={t('Decisions per person')}>
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">{t('Who')}</th>
                    <th scope="col">{t('Members')}</th>
                    <th scope="col">{t('Photos')}</th>
                    <th scope="col">{t('Verifications')}</th>
                    <th scope="col">{t('Complaints')}</th>
                    <th scope="col">{t('Ban appeals')}</th>
                    <th scope="col">{t('Total')}</th>
                  </tr>
                </thead>
                <tbody>
                  {report.data.staff.map((person) => (
                    <tr key={`${person.type}-${person.id}`}>
                      <th scope="row">
                        {person.name ?? t('Removed account')} ({person.type === 'MANAGER' ? 'manager' : 'moderator'} #{person.id})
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
