import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import type { Complaint, UserAdmin } from '@/types/account';
import { Role } from '@/types/enums';
import { ComplaintDetailPage } from './ComplaintDetailPage';
import { ComplaintsPage } from './ComplaintsPage';
import { PendingImagesPage } from './PendingImagesPage';
import { PhotoReviewsPage } from './PhotoReviewsPage';

/** V14 on the staff side: only moderators decide on photos; the review history; chat photo reports. */

const pendingPhoto = { id: 12, imageUrl: '/uploads/p.jpg', moderationStatus: 'PENDING', user: { id: 3, username: 'ayla', firstName: 'Ayla' } };

const person = (id: number, firstName: string): UserAdmin => ({
  id, username: firstName.toLowerCase(), firstName, lastName: 'Test', email: `${firstName.toLowerCase()}@example.test`,
  approved: true, banned: false, confirmed: false, personalityScore: 0, images: null,
});

const chatPhotoComplaint = (extra: Partial<Complaint> = {}): Complaint => ({
  id: 8,
  complainant: person(1, 'Ayla'),
  complained: person(2, 'Deniz'),
  reason: null,
  complaintDate: '2026-12-21T10:00:00',
  images: [{ imageUrl: '/uploads/copy.png' }] as unknown as Complaint['images'],
  status: 'OPEN',
  resolvedAt: null,
  resolvedByType: null,
  resolvedById: null,
  resolutionNote: null,
  category: 'CHAT_PHOTO',
  messageId: 501,
  ...extra,
});

describe('photo moderation for staff (V14)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lets a moderator approve a photo', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([pendingPhoto]) });
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
    renderWithProviders(<PendingImagesPage />, { role: Role.MODERATOR, userId: 9 });

    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Approve' }));

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/images/12/approve', null, expect.anything()));
    expect(screen.getByRole('link', { name: 'See the review history' })).toHaveAttribute('href', '/moderator/photo-reviews');
  });

  it('asks for a reason before rejecting', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([pendingPhoto]) });
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
    renderWithProviders(<PendingImagesPage />, { role: Role.MODERATOR, userId: 9 });

    await userEvent.click(await screen.findByRole('button', { name: 'Reject' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByRole('button', { name: 'Reject' })).toBeDisabled();
    await userEvent.click(dialog.getByRole('radio', { name: 'Shows a child' }));
    await userEvent.click(dialog.getByRole('button', { name: 'Reject' }));

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/images/12/reject', { reason: 'MINOR_IN_PHOTO' }, expect.anything()));
  });

  it('shows managers the queue without the decisions', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([pendingPhoto]) });
    renderWithProviders(<PendingImagesPage />, { role: Role.MANAGER, userId: 4 });

    expect(await screen.findByText('Uploaded by Ayla')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reject' })).not.toBeInTheDocument();
    expect(screen.getByText('Approving and rejecting photos is done by a moderator.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'See the review history' })).toHaveAttribute('href', '/manager/photo-reviews');
  });

  it('lists the review history with who decided and what it was before', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({
      data: page([
        {
          id: 1, imageId: 12, imageUrl: null, user: { id: 3, username: 'ayla', firstName: 'Ayla' },
          previousStatus: 'PENDING', decision: 'REJECTED', reason: 'NUDITY', reviewer: { type: 'MODERATOR', id: 9, name: 'Mia Mod' }, reviewedAt: '2026-12-21T10:00:00',
        },
      ]),
    });
    renderWithProviders(<PhotoReviewsPage />, { role: Role.MANAGER, userId: 4 });

    expect(await screen.findByText('Rejected')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: /Photo #12 of Ayla/ })).toBeInTheDocument();
    expect(screen.getByText(/By Mia Mod \(moderator #9\)/)).toHaveTextContent('was awaiting review');
    expect(screen.getByText(/Nudity or sexual content/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/api/moderation/image-reviews', expect.objectContaining({ params: { page: 0, size: 20 } }));
  });

  it('lists reported chat photos under their own heading', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([chatPhotoComplaint()]) });
    renderWithProviders(<ComplaintsPage />, { role: Role.MODERATOR, userId: 9 });

    await userEvent.click(await screen.findByRole('button', { name: 'Chat photos' }));

    expect(screen.getByRole('heading', { level: 2, name: 'Reported chat photos' })).toBeInTheDocument();
    await waitFor(() => expect(get.mock.calls.at(-1)?.[1]).toMatchObject({ params: { category: 'CHAT_PHOTO', status: 'OPEN' } }));
    expect(screen.getByText('No reason given.')).toBeInTheDocument();
    expect(screen.getAllByText('Chat photo').length).toBeGreaterThan(0);
  });

  it('shows the reported photo and lets a moderator ban the sender', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: chatPhotoComplaint() });
    renderWithProviders(
      <Routes>
        <Route path="/moderator/complaints/:complaintId" element={<ComplaintDetailPage />} />
      </Routes>,
      { role: Role.MODERATOR, userId: 9, path: '/moderator/complaints/8' },
    );

    expect(await screen.findByRole('heading', { name: 'Reported photo' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'The reported chat photo' })).toBeInTheDocument();
    expect(screen.getByText('Sent by')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /^Ban/ })).toBeInTheDocument();
  });
});
