import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Route, Routes } from 'react-router';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import type { Complaint, UserAdmin } from '@/types/account';
import { Role } from '@/types/enums';
import { ComplaintDetailPage } from './ComplaintDetailPage';
import { ComplaintsPage } from './ComplaintsPage';

/** F11 on the staff side: status filter, every screenshot, resolving (moderators), removed accounts. */

const person = (id: number, firstName: string): UserAdmin => ({
  id, username: firstName.toLowerCase(), firstName, lastName: 'Test', email: `${firstName.toLowerCase()}@example.test`,
  approved: true, banned: false, confirmed: false, personalityScore: 0, images: null,
});

const complaint = (extra: Partial<Complaint> = {}): Complaint => ({
  id: 4,
  complainant: person(1, 'Ayla'),
  complained: person(2, 'Deniz'),
  reason: 'Sent rude messages again and again.',
  complaintDate: '2026-11-20T10:00:00',
  // Evidence images carry only their URL (no id, no moderation status).
  images: [{ imageUrl: '/uploads/a.jpg' }, { imageUrl: '/uploads/b.jpg' }, { imageUrl: '/uploads/c.jpg' }] as unknown as Complaint['images'],
  status: 'OPEN',
  resolvedAt: null,
  resolvedByType: null,
  resolvedById: null,
  resolutionNote: null,
  ...extra,
});

function renderDetail(role: Role) {
  return renderWithProviders(
    <Routes>
      <Route path="/moderator/complaints/:complaintId" element={<ComplaintDetailPage />} />
    </Routes>,
    { role, userId: 9, path: '/moderator/complaints/4' },
  );
}

describe('staff complaints (F11)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists open complaints first and asks the server for the chosen status', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([complaint()]) });
    renderWithProviders(<ComplaintsPage />, { role: Role.MODERATOR, userId: 9 });

    expect(await screen.findByText(/3 screenshots/)).toBeInTheDocument();
    expect(get).toHaveBeenLastCalledWith('/api/complaints', expect.objectContaining({ params: expect.objectContaining({ status: 'OPEN' }) }));

    await userEvent.click(screen.getByRole('button', { name: 'All' }));
    await waitFor(() => expect(get.mock.calls.at(-1)?.[1]).toMatchObject({ params: { page: 0, size: 20 } }));
    expect((get.mock.calls.at(-1)?.[1] as { params: object }).params).not.toHaveProperty('status');
  });

  it('shows every screenshot and lets a moderator resolve with an outcome', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: complaint() });
    const put = vi.spyOn(http, 'put').mockResolvedValue({
      data: complaint({ status: 'RESOLVED', resolvedAt: '2026-11-21T09:00:00', resolvedByType: 'MODERATOR', resolvedById: 9, resolution: 'ACTION_TAKEN' }),
    });
    renderDetail(Role.MODERATOR);

    expect(await screen.findAllByRole('img', { name: /Screenshot \d of 3/ })).toHaveLength(3);
    expect(screen.getByRole('button', { name: 'Mark as resolved' })).toBeDisabled();
    await userEvent.click(screen.getByRole('radio', { name: 'Action taken' }));
    await userEvent.click(screen.getByRole('button', { name: 'Mark as resolved' }));

    expect(put).toHaveBeenCalledWith('/api/complaints/4/resolve', { resolution: 'ACTION_TAKEN' }, expect.anything());
    expect(await screen.findByText(/Resolved on/)).toBeInTheDocument();
    expect(screen.getByText('Outcome: Action taken')).toBeInTheDocument();
  });

  it('managers see the state but cannot resolve or delete', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: complaint() });
    renderDetail(Role.MANAGER);

    expect(await screen.findByText(/Resolving it is done by a moderator/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Mark as resolved' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete complaint' })).not.toBeInTheDocument();
  });

  it('shows a removed account instead of failing', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: complaint({ complainant: null }) });
    renderDetail(Role.MODERATOR);

    expect(await screen.findByText('A removed account')).toBeInTheDocument();
  });
});
