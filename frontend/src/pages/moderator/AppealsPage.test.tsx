import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { AppealsPage } from './AppealsPage';

const appeal = {
  id: 4,
  message: 'My account was used by somebody else.',
  createdAt: '2027-01-02T10:00:00',
  user: { id: 9, username: 'ada', firstName: 'Ada' },
  reason: 'SPAM',
  bannedAt: '2027-01-01T10:00:00',
  bannedBy: { type: 'MODERATOR', id: 2, name: 'Mo Dean' },
};

describe('AppealsPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows the ban and the message, and lifts the ban after a confirmation', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([appeal]) });
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
    renderWithProviders(<AppealsPage />, { role: Role.MANAGER });

    expect(await screen.findByText(appeal.message)).toBeInTheDocument();
    expect(screen.getByText(/by Mo Dean/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Lift the ban' }));
    expect(put).not.toHaveBeenCalled();
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Lift the ban' }));
    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/appeals/4/accept'));
  });

  it('shows why a moderator cannot keep their own ban', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([appeal]) });
    vi.spyOn(http, 'put').mockRejectedValue(new ApiError({ kind: 'http', status: 409, code: 'OWN_DECISION', message: 'Somebody else has to decide.' }));
    renderWithProviders(<AppealsPage />, { role: Role.MODERATOR });
    await userEvent.click(await screen.findByRole('button', { name: 'Keep the ban' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Keep the ban' }));
    expect(await screen.findByText('Somebody else has to decide.')).toBeInTheDocument();
  });
});
