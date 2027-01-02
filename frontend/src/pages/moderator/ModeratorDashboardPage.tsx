import { useQuery } from '@tanstack/react-query';
import { MemberStats } from '@/components/staff/MemberStats';
import { QueueRow } from '@/components/staff/QueueRow';
import { listAppeals, listComplaints, listPendingImages, listPendingUsers } from '@/features/moderation/moderationApi';
import { listVerifications } from '@/features/verification/verificationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { MODERATOR_ROUTES } from '@/routes';

/** Counts come from one-item pages: the backend has no statistics endpoint for these queues. */
export function ModeratorDashboardPage() {
  usePageTitle(t('Moderation'));
  const users = useQuery({ queryKey: ['moderation', 'count', 'users'], queryFn: async ({ signal }) => (await listPendingUsers({ page: 0, size: 1 }, signal)).totalElements });
  const images = useQuery({ queryKey: ['moderation', 'count', 'images'], queryFn: async ({ signal }) => (await listPendingImages({ page: 0, size: 1 }, signal)).totalElements });
  const verifications = useQuery({ queryKey: ['moderation', 'count', 'verifications'], queryFn: async ({ signal }) => (await listVerifications({ page: 0, size: 1 }, signal)).totalElements });
  const complaints = useQuery({ queryKey: ['moderation', 'count', 'complaints'], queryFn: async ({ signal }) => (await listComplaints({ page: 0, size: 1, status: 'OPEN' }, signal)).totalElements });
  const appeals = useQuery({ queryKey: ['moderation', 'count', 'appeals'], queryFn: async ({ signal }) => (await listAppeals({ page: 0, size: 1 }, signal)).totalElements });

  return (
    <div className="container page">
      <h1 className="page__title">{t('Moderation')}</h1>
      <p className="form-note">{t('What is waiting for review right now.')}</p>
      <ul className="queue-rows">
        <QueueRow title={t('People awaiting approval')} to={MODERATOR_ROUTES.pendingUsers} count={users.data} error={users.error} />
        <QueueRow title={t('Photos awaiting review')} to={MODERATOR_ROUTES.pendingImages} count={images.data} error={images.error} />
        <QueueRow title={t('Profile verifications')} to={MODERATOR_ROUTES.verifications} count={verifications.data} error={verifications.error} />
        <QueueRow title={t('Open complaints')} to={MODERATOR_ROUTES.complaints} count={complaints.data} error={complaints.error} />
        <QueueRow title={t('Ban appeals')} to={MODERATOR_ROUTES.appeals} count={appeals.data} error={appeals.error} />
      </ul>
      <MemberStats />
    </div>
  );
}

