import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { listAppeals, listComplaints, listPendingImages } from '@/features/moderation/moderationApi';
import { listStaff } from '@/features/staff/staffApi';
import { MemberStats } from '@/components/staff/MemberStats';
import { QueueRow } from '@/components/staff/QueueRow';
import { listVerifications } from '@/features/verification/verificationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { MANAGER_ROUTES } from '@/routes';

const total = (load: (signal?: AbortSignal) => Promise<{ totalElements: number }>) => async ({ signal }: { signal: AbortSignal }) =>
  (await load(signal)).totalElements;

/**
 * The manager's overview. Counts come from one-item pages. The member-approval queue admits moderators only; how long
 * it is shows in Reports.
 */
export function ManagerDashboardPage() {
  usePageTitle(t('Management'));
  const moderators = useQuery({ queryKey: ['staff', 'count', 'moderator'], queryFn: total((signal) => listStaff('moderator', { page: 0, size: 1 }, signal)) });
  const managers = useQuery({ queryKey: ['staff', 'count', 'manager'], queryFn: total((signal) => listStaff('manager', { page: 0, size: 1 }, signal)) });
  const images = useQuery({ queryKey: ['moderation', 'count', 'images'], queryFn: total((signal) => listPendingImages({ page: 0, size: 1 }, signal)) });
  const verifications = useQuery({ queryKey: ['moderation', 'count', 'verifications'], queryFn: total((signal) => listVerifications({ page: 0, size: 1 }, signal)) });
  const complaints = useQuery({ queryKey: ['moderation', 'count', 'complaints'], queryFn: total((signal) => listComplaints({ page: 0, size: 1, status: 'OPEN' }, signal)) });
  const appeals = useQuery({ queryKey: ['moderation', 'count', 'appeals'], queryFn: total((signal) => listAppeals({ page: 0, size: 1 }, signal)) });

  return (
    <div className="container page">
      <h1 className="page__title">{t('Management')}</h1>
      <p className="form-note">{t('Staff accounts and what is waiting for review.')}</p>
      <ul className="queue-rows">
        <QueueRow title={t('Moderators')} to={MANAGER_ROUTES.moderators} count={moderators.data} error={moderators.error} />
        <QueueRow title={t('Managers')} to={MANAGER_ROUTES.managers} count={managers.data} error={managers.error} />
        <QueueRow title={t('Photos awaiting review')} to={MANAGER_ROUTES.pendingImages} count={images.data} error={images.error} />
        <QueueRow title={t('Profile verifications')} to={MANAGER_ROUTES.verifications} count={verifications.data} error={verifications.error} />
        <QueueRow title={t('Open complaints')} to={MANAGER_ROUTES.complaints} count={complaints.data} error={complaints.error} />
        <QueueRow title={t('Ban appeals')} to={MANAGER_ROUTES.appeals} count={appeals.data} error={appeals.error} />
      </ul>
      <p>
        <Link to={MANAGER_ROUTES.reports}>{t('See activity and moderation reports')}</Link>
      </p>
      <MemberStats />
    </div>
  );
}
