import { useState } from 'react';
import { useInfiniteQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { adminName } from '@/utils/format';
import { listComplaints } from '@/features/moderation/moderationApi';
import { usePageTitle } from '@/hooks/usePageTitle';
import { useStaffArea } from '@/features/staff/useStaffArea';
import { ComplaintCategory, ComplaintStatus, type Complaint, type UserAdmin } from '@/types/account';
import { cx } from '@/utils/cx';
import { formatDate, nextPageParam, truncate } from '@/utils/format';

type Filter = ComplaintStatus | 'ALL';

const FILTERS: ReadonlyArray<{ value: Filter; label: string }> = [
  { value: ComplaintStatus.OPEN, label: 'Open' },
  { value: ComplaintStatus.RESOLVED, label: 'Resolved' },
  { value: 'ALL', label: 'All' },
];

type Kind = ComplaintCategory | 'ALL';

/** V14: member reports (the report form) and reported chat photos are reviewed under their own headings. */
const KINDS: ReadonlyArray<{ value: Kind; label: string; title: string }> = [
  { value: 'ALL', label: 'All reports', title: 'All reports' },
  { value: ComplaintCategory.PROFILE, label: 'Member reports', title: 'Member reports' },
  { value: ComplaintCategory.CHAT_PHOTO, label: 'Chat photos', title: 'Reported chat photos' },
];

function isChatPhoto(complaint: Complaint): boolean {
  return complaint.category === ComplaintCategory.CHAT_PHOTO;
}

/** A party whose member row no longer exists (complaints from before account tombstones). */
function partyName(user: UserAdmin | null): string {
  return user ? adminName(user) : 'A removed account';
}

export function ComplaintsPage() {
  const { routes } = useStaffArea();
  usePageTitle('Complaints');
  const [filter, setFilter] = useState<Filter>(ComplaintStatus.OPEN);
  const [kind, setKind] = useState<Kind>('ALL');
  const complaints = useInfiniteQuery({
    queryKey: ['moderation', 'complaints', filter, kind],
    queryFn: ({ pageParam, signal }) =>
      listComplaints(
        { page: pageParam, size: 20, ...(filter === 'ALL' ? {} : { status: filter }), ...(kind === 'ALL' ? {} : { category: kind }) },
        signal,
      ),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
  });
  const items = complaints.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <div className="container page">
      <h1 className="page__title">Complaints</h1>
      <div className="segmented" role="group" aria-label="Kind of report">
        {KINDS.map((option) => (
          <button
            key={option.value}
            type="button"
            className={cx('segmented__option', kind === option.value && 'is-active')}
            aria-pressed={kind === option.value}
            onClick={() => setKind(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>
      <h2 className="profile__heading">{KINDS.find((option) => option.value === kind)?.title}</h2>
      {kind === ComplaintCategory.CHAT_PHOTO && (
        <p className="form-note">
          Photos members received in a chat and reported. Chat photos are not reviewed before they are sent; open a report to see the photo and act on the sender.
        </p>
      )}
      <div className="segmented" role="group" aria-label="Show complaints">
        {FILTERS.map((option) => (
          <button
            key={option.value}
            type="button"
            className={cx('segmented__option', filter === option.value && 'is-active')}
            aria-pressed={filter === option.value}
            onClick={() => setFilter(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>
      <p className="form-note">Newest first.</p>
      {complaints.isPending ? (
        <ListSkeleton label="Loading" />
      ) : complaints.isError ? (
        <ErrorState error={complaints.error} onRetry={() => void complaints.refetch()} fallback="We couldn't load the complaints." />
      ) : items.length === 0 ? (
        <EmptyState title={filter === ComplaintStatus.OPEN ? 'No open complaints' : 'No complaints'} />
      ) : (
        <>
          <ul className="complaints">
            {items.map((complaint) => (
              <li key={complaint.id} className="complaint-row">
                <div>
                  <p className="complaint-row__parties">
                    <strong>{partyName(complaint.complainant)}</strong> reported{' '}
                    {isChatPhoto(complaint) ? 'a chat photo from ' : ''}
                    <strong>{partyName(complaint.complained)}</strong>{' '}
                    {isChatPhoto(complaint) && <span className="badge">Chat photo</span>}{' '}
                    <span className={complaint.status === ComplaintStatus.RESOLVED ? 'badge badge--ok' : 'badge badge--wait'}>
                      {complaint.status === ComplaintStatus.RESOLVED ? 'Resolved' : 'Open'}
                    </span>
                  </p>
                  <p className="complaint-row__reason">{complaint.reason ? truncate(complaint.reason, 160) : 'No reason given.'}</p>
                  <p className="person__meta">
                    {formatDate(complaint.complaintDate)}
                    {!isChatPhoto(complaint) &&
                      (complaint.images?.length ?? 0) > 0 &&
                      ` · ${complaint.images?.length} screenshot${complaint.images?.length === 1 ? '' : 's'}`}
                  </p>
                </div>
                <Link to={routes.complaint(complaint.id)} className="btn btn--secondary">
                  Open
                </Link>
              </li>
            ))}
          </ul>
          <LoadMore hasMore={complaints.hasNextPage} loading={complaints.isFetchingNextPage} onClick={() => void complaints.fetchNextPage()} />
        </>
      )}
    </div>
  );
}
