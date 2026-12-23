import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ApiError } from '@/api/errors';
import { http } from '@/api/axiosInstance';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { DeleteAccountSection } from './DeleteAccountSection';

describe('DeleteAccountSection', () => {
  afterEach(() => vi.restoreAllMocks());

  async function openAndConfirm(password: string) {
    await userEvent.click(screen.getByRole('button', { name: 'Delete my account' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Your password'), password);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Delete permanently' }));
    return dialog;
  }

  it('sends DELETE /api/users/{own id} with the password in the body', async () => {
    const del = vi.spyOn(http, 'delete').mockResolvedValue({ status: 204 });
    renderWithProviders(<DeleteAccountSection />, { role: Role.USER, userId: 42 });

    await openAndConfirm('Password12345');

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/users/42', { data: { password: 'Password12345' }, signal: undefined }));
  });

  it('shows a wrong password on the field and keeps the dialog open', async () => {
    vi.spyOn(http, 'delete').mockRejectedValue(new ApiError({ kind: 'http', status: 400, code: 'INVALID_PASSWORD', message: 'The password is incorrect.' }));
    renderWithProviders(<DeleteAccountSection />, { role: Role.USER, userId: 42 });

    const dialog = await openAndConfirm('wrong-one');

    expect(await within(dialog).findByText('That is not your password.')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Delete permanently' })).toBeEnabled();
  });
});
