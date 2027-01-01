import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '@/api/errors';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { StaffAccountsPage } from './StaffAccountsPage';

const me = { id: 1, firstName: 'Mia', lastName: 'Boss', email: 'mia@example.test', birthDate: null, startDate: null, phone: '+905550000001', imageUrl: null };
const other = { ...me, id: 2, firstName: 'Ole', lastName: 'Lead', email: 'ole@example.test', phone: '+905550000002' };

describe('StaffAccountsPage (manager)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists managers from the API and never offers to remove yourself', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([me, other]) });
    renderWithProviders(<StaffAccountsPage kind="manager" />, { role: Role.MANAGER, userId: 1 });

    const mine = (await screen.findByText('Mia Boss')).closest('li')!;
    const theirs = screen.getByText('Ole Lead').closest('li')!;
    expect(within(mine).queryByRole('button', { name: 'Remove' })).not.toBeInTheDocument();
    expect(within(theirs).getByRole('button', { name: 'Remove' })).toBeInTheDocument();
  });

  it('removes another manager after confirmation and reloads the list', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([me, other]) });
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ status: 204 });
    renderWithProviders(<StaffAccountsPage kind="manager" />, { role: Role.MANAGER, userId: 1 });

    const theirs = (await screen.findByText('Ole Lead')).closest('li')!;
    await userEvent.click(within(theirs).getByRole('button', { name: 'Remove' }));
    await userEvent.click(screen.getByRole('button', { name: 'Remove account' }));

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/admin/managers/2', expect.anything()));
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(1));
  });

  it('hires a moderator and shows the server conflict message without losing the form', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: page([]) });
    const post = vi
      .spyOn(http, 'post')
      .mockRejectedValue(new ApiError({ kind: 'http', status: 409, code: 'DUPLICATE_RESOURCE', message: 'Email is already in use', fieldErrors: {} }));
    renderWithProviders(<StaffAccountsPage kind="moderator" />, { role: Role.MANAGER });

    await userEvent.click((await screen.findAllByRole('button', { name: 'Hire a moderator' }))[0]!);
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('First name'), 'Ada');
    await userEvent.type(within(dialog).getByLabelText('Last name'), 'Staff');
    await userEvent.type(within(dialog).getByLabelText('E-mail'), 'ada@example.test');
    await userEvent.type(within(dialog).getByLabelText('Phone'), '+905551112233');
    await userEvent.type(within(dialog).getByLabelText('Initial password'), 'Password12345');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Hire' }));

    await waitFor(() => expect(post).toHaveBeenCalledWith('/api/admin/moderators', expect.any(FormData), expect.anything()));
    expect(await within(dialog).findByText(/already used by another account/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('First name')).toHaveValue('Ada');
  });
});
