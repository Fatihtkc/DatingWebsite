import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { ModerationActions } from './ModerationActions';

const MEMBER = { id: 12, approved: false, banned: false, confirmed: true, personalityScore: 4 };
const ADMIN_DTO = { ...MEMBER, username: 'm', firstName: 'M', lastName: 'X', email: 'm@example.test', images: [] };

describe('ModerationActions', () => {
  afterEach(() => vi.restoreAllMocks());

  it('a moderator approves through the moderation endpoint', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...ADMIN_DTO, approved: true } });
    renderWithProviders(<ModerationActions user={MEMBER} name="M" />, { role: Role.MODERATOR });

    await userEvent.click(screen.getByRole('button', { name: 'Approve' }));
    await userEvent.click(screen.getAllByRole('button', { name: 'Approve' }).at(-1)!);

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/approve-user/12', null, expect.anything()));
  });

  it('a manager bans through PUT /api/admin/users/{id} with all four current flags', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...ADMIN_DTO, banned: true } });
    renderWithProviders(<ModerationActions user={MEMBER} name="M" />, { role: Role.MANAGER });

    await userEvent.click(screen.getByRole('button', { name: 'Ban' }));
    await userEvent.click(screen.getAllByRole('button', { name: 'Ban' }).at(-1)!);

    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/api/admin/users/12', { approved: false, banned: true, confirmed: true, personalityScore: 4 }, expect.anything()),
    );
  });

  it('a manager is not offered the actions when the flags are unknown (the endpoint would overwrite them)', () => {
    renderWithProviders(<ModerationActions user={{ id: 12, approved: false, banned: false }} name="M" />, { role: Role.MANAGER });

    expect(screen.queryByRole('button', { name: 'Ban' })).not.toBeInTheDocument();
    expect(screen.getByText(/Open this person from the people search/)).toBeInTheDocument();
  });
});
