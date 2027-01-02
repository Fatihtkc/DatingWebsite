import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { VerificationsPage } from './VerificationsPage';

const ITEM = {
  id: 5,
  pose: 'PEACE_SIGN',
  selfieUrl: '/uploads/11111111-1111-4111-8111-111111111111.jpg',
  submittedAt: '2027-01-02T10:00:00',
  user: { id: 12, username: 'ada', firstName: 'Ada' },
  photos: [{ id: 1, imageUrl: '/uploads/22222222-2222-4222-8222-222222222222.jpg', moderationStatus: 'APPROVED' }],
};

describe('VerificationsPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lets a moderator verify, or reject with a reason', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([ITEM]) });
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
    renderWithProviders(<VerificationsPage />, { role: Role.MODERATOR, userId: 9 });

    expect(await screen.findByText(/Make a peace sign/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Same person, verify' }));
    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/verifications/5/approve'));

    await userEvent.click(screen.getByRole('button', { name: 'Reject' }));
    const confirm = screen.getAllByRole('button', { name: 'Reject' }).at(-1)!;
    expect(confirm).toBeDisabled();
    await userEvent.click(screen.getByLabelText('Not the person in the photos'));
    await userEvent.click(confirm);
    await waitFor(() => expect(put).toHaveBeenLastCalledWith('/api/moderation/verifications/5/reject', { reason: 'DIFFERENT_PERSON' }));
  });

  it('shows managers the queue without decisions', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([ITEM]) });
    renderWithProviders(<VerificationsPage />, { role: Role.MANAGER, userId: 4 });

    expect(await screen.findByText(/A moderator decides/)).toBeInTheDocument();
    await screen.findByText(/Make a peace sign/);
    expect(screen.queryByRole('button', { name: /verify|Reject/ })).not.toBeInTheDocument();
  });
});
