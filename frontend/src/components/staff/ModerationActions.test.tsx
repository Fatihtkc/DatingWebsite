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

  it('a manager bans through the same endpoint, with a reason from the list', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: { ...ADMIN_DTO, banned: true } });
    renderWithProviders(<ModerationActions user={MEMBER} name="M" />, { role: Role.MANAGER });

    await userEvent.click(screen.getByRole('button', { name: 'Ban' }));
    expect(screen.getAllByRole('button', { name: 'Ban' }).at(-1)).toBeDisabled();
    await userEvent.click(screen.getByRole('radio', { name: 'Fraud or asking for money' }));
    await userEvent.click(screen.getAllByRole('button', { name: 'Ban' }).at(-1)!);

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/moderation/ban-user/12', { reason: 'SCAM' }, expect.anything()));
  });
});
