import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews';
import { ModerationActions } from '@/components/staff/ModerationActions';
import { ReasonPicker } from '@/components/staff/ReasonPicker';
import { COMPLAINT_OUTCOMES, reasonLabel } from '@/features/moderation/reasons';
import { rich, t } from '@/i18n';
import { adminName } from '@/utils/format';
import { deleteComplaint, getComplaint, resolveComplaint } from '@/features/moderation/moderationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { ComplaintCategory, ComplaintStatus, type Complaint, type UserAdmin } from '@/types/account';
import type { ComplaintResolution } from '@/types/enums';
import { formatDate } from '@/utils/format';

function Party({ label, user }: { label: string; user: UserAdmin | null }) {
  const { routes } = useStaffArea();
  if (!user) {
    return (
      <div className="party">
        <p className="party__label">{label}</p>
        <p>{t('A removed account')}</p>
        <p className="person__meta">{t('This account no longer exists.')}</p>
      </div>
    );
  }
  return (
    <div className="party">
      <p className="party__label">{label}</p>
      <p>
        <Link to={routes.user(user.id)} state={{ admin: user }}>
          {adminName(user)}
        </Link>
      </p>
      <p className="person__meta">
        @{user.username}
        {user.email ? ` · ${user.email}` : ''}
      </p>
      <p className="badges">
        <span className={user.approved ? 'badge badge--ok' : 'badge badge--wait'}>{user.approved ? t('Approved') : t('Awaiting approval')}</span>
        {user.banned &&  <span className="badge badge--bad">{t('Banned')}</span>}
      </p>
    </div>
  );
}

function ResolveForm({ complaint, onResolved }: { complaint: Complaint; onResolved: (next: Complaint) => void }) {
  const queryClient = useQueryClient();
  const [outcome, setOutcome] = useState<ComplaintResolution | null>(null);
  const resolve = useMutation({
    mutationFn: (choice: ComplaintResolution) => resolveComplaint(complaint.id, choice),
    onSuccess: (next) => {
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
      onResolved(next);
    },
  });

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (outcome) resolve.mutate(outcome);
  }

  return (
    <form className="resolve-form" noValidate onSubmit={onSubmit}>
      {resolve.isError && <Alert tone="error">{toUserMessage(resolve.error, t("We couldn't resolve the complaint."))}</Alert>}
      <ReasonPicker legend={t('Outcome')} choices={COMPLAINT_OUTCOMES} value={outcome} onChange={setOutcome} />
      <p className="form-note">{t('Only staff see it. The complaint and its screenshots are kept.')}</p>
      <Button type="submit" loading={resolve.isPending} disabled={outcome === null}>
        {t('Mark as resolved')}
      </Button>
    </form>
  );
}

function ComplaintView({ complaint: initial }: { complaint: Complaint }) {
  const { routes, isModerator } = useStaffArea();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [complaint, setComplaint] = useState(initial);
  const [reported, setReported] = useState<UserAdmin | null>(initial.complained);
  const [dismissing, setDismissing] = useState(false);

  const dismiss = useMutation({
    mutationFn: () => deleteComplaint(complaint.id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['moderation'] });
      navigate(routes.complaints, { replace: true });
    },
  });

  const evidence = complaint.images ?? [];
  const resolved = complaint.status === ComplaintStatus.RESOLVED;
  // V14: a reported chat photo; its evidence is the copy of that photo (it stays when the chat is deleted).
  const chatPhoto = complaint.category === ComplaintCategory.CHAT_PHOTO;

  return (
    <>
      <p className="person__meta">
        {t('Filed on {date}', { date: formatDate(complaint.complaintDate) })}{' '}
        <span className={resolved ? 'badge badge--ok' : 'badge badge--wait'}>{resolved ? t('Resolved') : t('Open')}</span>{' '}
        {chatPhoto &&  <span className="badge">{t('Chat photo')}</span>}
      </p>
      <div className="parties">
        <Party label={t('Reported by')} user={complaint.complainant} />
        <Party label={chatPhoto ? t('Sent by') : t('Reported person')} user={reported} />
      </div>

      <section className="profile__section" aria-labelledby="reason-heading">
        <h2 id="reason-heading" className="profile__heading">
          {t('What happened')}
        </h2>
        {complaint.reason ? <p className="complaint-reason">{complaint.reason}</p> :  <p className="form-note">{t('No reason given.')}</p>}
      </section>

      <section className="profile__section" aria-labelledby="evidence-heading">
        <h2 id="evidence-heading" className="profile__heading">
          {chatPhoto ? t('Reported photo') : t('Screenshots')}
        </h2>
        {evidence.length === 0 ? (
          <p className="form-note">{chatPhoto ? t('The photo is no longer available.') : t('No screenshots were attached.')}</p>
        ) : (
          <ul className="photo-grid photo-grid--large">
            {evidence.map((image, index) => (
              <li key={image.imageUrl ?? index} className="photo-grid__item">
                <ProfileImage
                  src={image.imageUrl}
                  alt={chatPhoto ? t('The reported chat photo') : t('Screenshot {index} of {count}', { index: index + 1, count: evidence.length })}
                  initial=""
                />
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="profile__section" aria-labelledby="status-heading">
        <h2 id="status-heading" className="profile__heading">
          {t('Resolution')}
        </h2>
        {resolved ? (
          <div className="resolution">
            <p>
              {[
                t('Resolved'),
                formatDate(complaint.resolvedAt),
                `${complaint.resolvedByType === 'MANAGER' ? t('Manager') : t('Moderator')} #${complaint.resolvedById ?? '?'}`,
              ]
                .filter(Boolean)
                .join(' · ')}
            </p>
            {complaint.resolution &&  <p>{t('Outcome: {reasonLabel}', { reasonLabel: reasonLabel(COMPLAINT_OUTCOMES, complaint.resolution) })}</p>}
            {complaint.resolutionNote && <p className="complaint-reason">{complaint.resolutionNote}</p>}
          </div>
        ) : isModerator ? (
          <ResolveForm complaint={complaint} onResolved={setComplaint} />
        ) : (
          <p className="form-note">{t('This complaint is open. Resolving it is done by a moderator.')}</p>
        )}
      </section>

      <section className="profile__section" aria-labelledby="actions-heading">
        <h2 id="actions-heading" className="profile__heading">
          {t('Actions')}
        </h2>
        <div className="profile__actions">
          {reported && <ModerationActions user={reported} name={adminName(reported)} onUpdated={setReported} />}
          {/* DELETE /api/complaints/{id} admits moderators only. */}
          {isModerator && (
            <Button variant="ghost" onClick={() => setDismissing(true)}>
              {t('Delete complaint')}
            </Button>
          )}
        </div>
        {!isModerator &&  <p className="form-note">{t('Deleting a complaint is done by a moderator.')}</p>}
      </section>

      <ConfirmDialog
        open={dismissing}
        title={t('Delete this complaint?')}
        confirmLabel={t('Delete permanently')}
        destructive
        busy={dismiss.isPending}
        error={dismiss.isError ? toUserMessage(dismiss.error, t("We couldn't delete the complaint.")) : null}
        onConfirm={() => dismiss.mutate()}
        onCancel={() => {
          if (!dismiss.isPending) {
            setDismissing(false);
            dismiss.reset();
          }
        }}
      >
        <p>
          {rich('Deleting {strong} the complaint and its screenshots. To close it and keep the record, mark it as resolved instead. This cannot be undone.', { strong: <strong>{t('permanently removes')}</strong> })}
        </p>
      </ConfirmDialog>
    </>
  );
}

export function ComplaintDetailPage() {
  const { routes } = useStaffArea();
  const { complaintId } = useParams();
  const id = complaintId !== undefined && /^\d+$/.test(complaintId) ? Number(complaintId) : null;
  usePageTitle(t('Complaint'));

  const complaint = useQuery({
    queryKey: ['moderation', 'complaint', id],
    queryFn: ({ signal }) => getComplaint(id ?? 0, signal),
    enabled: id !== null,
    retry: false,
  });

  let content;
  if (id === null || (complaint.error instanceof ApiError && complaint.error.status === 404)) {
    content =  <EmptyState title={t('Complaint not found')}>{t('It may already have been deleted.')}</EmptyState>;
  } else if (complaint.isPending) {
    content = <LoadingState label={t('Loading complaint')} />;
  } else if (complaint.isError) {
    content = <ErrorState error={complaint.error} onRetry={() => void complaint.refetch()} fallback={t("We couldn't load this complaint.")} />;
  } else {
    content = <ComplaintView key={complaint.data.id} complaint={complaint.data} />;
  }

  return (
    <div className="container page page--narrow">
      <div className="page__back">
        <Link to={routes.complaints} className="btn btn--ghost">
          {t('← Complaints')}
        </Link>
      </div>
      <h1 className="page__title">{t('Complaint')}</h1>
      {content}
    </div>
  );
}
