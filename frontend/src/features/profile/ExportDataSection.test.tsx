import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { ApiError, normalizeApiError } from '@/api/errors';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { AxiosError, type AxiosResponse } from 'axios';
import { ExportDataSection } from './ExportDataSection';

describe('ExportDataSection', () => {
  afterEach(() => vi.restoreAllMocks());

  it('asks for the password and saves the file', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:zip');
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: new ArrayBuffer(4) });
    renderWithProviders(<ExportDataSection />, { role: Role.USER, userId: 3 });

    await userEvent.type(screen.getByLabelText('Password to download'), 'Password12345');
    await userEvent.click(screen.getByRole('button', { name: 'Download my data' }));

    expect(await screen.findByText('Your download has started.')).toBeInTheDocument();
    expect(click).toHaveBeenCalledOnce();
    expect(post).toHaveBeenCalledWith('/api/users/me/export', { password: 'Password12345' }, expect.objectContaining({ responseType: 'arraybuffer' }));
    expect(screen.getByLabelText('Password to download')).toHaveValue('');
  });

  it('shows a wrong password on the field', async () => {
    vi.spyOn(http, 'post').mockRejectedValue(new ApiError({ kind: 'http', status: 400, code: 'INVALID_PASSWORD', message: 'x' }));
    renderWithProviders(<ExportDataSection />, { role: Role.USER, userId: 3 });
    await userEvent.type(screen.getByLabelText('Password to download'), 'nope');
    await userEvent.click(screen.getByRole('button', { name: 'Download my data' }));
    expect(await screen.findByText('That is not your password.')).toBeInTheDocument();
  });

  it('reads the error of a refused download, which arrives as bytes', () => {
    const data = new TextEncoder().encode(JSON.stringify({ code: 'INVALID_PASSWORD', message: 'The password is incorrect.' })).buffer;
    const error = normalizeApiError(new AxiosError('x', undefined, undefined, undefined, { status: 400, data } as AxiosResponse));
    expect(error.code).toBe('INVALID_PASSWORD');
  });
});
