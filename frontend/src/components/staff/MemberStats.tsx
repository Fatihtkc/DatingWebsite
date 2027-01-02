import { useQuery } from '@tanstack/react-query';
import { ErrorState, LoadingState } from '@/components/common/StateViews';
import { GENDER_OPTIONS, optionLabel, RELATIONSHIP_OPTIONS } from '@/features/profile/options';
import { getUserStats } from '@/features/staff/staffApi';
import { locale, t } from '@/i18n';
import type { Gender, RelationshipType } from '@/types/enums';

/**
 * GET /api/stats (moderators and managers since F12). Deleted accounts are not counted, and the average age is
 * the mean of completed years on today's date, shown with one decimal.
 */
export function MemberStats() {
  const stats = useQuery({ queryKey: ['moderation', 'stats'], queryFn: ({ signal }) => getUserStats(signal) });

  return (
    <section className="profile__section" aria-labelledby="stats-heading">
      <h2 id="stats-heading" className="profile__heading">
        {t('Members')}
      </h2>
      {stats.isPending ? (
        <LoadingState label={t('Loading member statistics')} />
      ) : stats.isError ? (
        <ErrorState error={stats.error} onRetry={() => void stats.refetch()} fallback={t("We couldn't load the statistics.")} />
      ) : (
        <dl className="facts">
          <div className="facts__row">
            <dt>{t('Members')}</dt>
            <dd>{stats.data.totalUsers ?? '–'}</dd>
          </div>
          <div className="facts__row">
            <dt>{t('Average age')}</dt>
            <dd>{stats.data.averageAge === null ? '–' : stats.data.averageAge.toLocaleString(locale(), { minimumFractionDigits: 1, maximumFractionDigits: 1 })}</dd>
          </div>
          {(stats.data.genderDistribution ?? []).map((row) => (
            <div key={row.gender ?? 'unknown'} className="facts__row">
              <dt>{optionLabel(GENDER_OPTIONS, row.gender as Gender | null) ?? t('Not given')}</dt>
              <dd>{row.count ?? 0}</dd>
            </div>
          ))}
          {(stats.data.relationshipTypes ?? []).map((row) => (
            <div key={row.relationshipType ?? 'unknown'} className="facts__row">
              <dt>{t('Looking for: {optionLabel}', { optionLabel: optionLabel(RELATIONSHIP_OPTIONS, row.relationshipType as RelationshipType | null) ?? t('Not given') })}</dt>
              <dd>{row.count ?? 0}</dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}
