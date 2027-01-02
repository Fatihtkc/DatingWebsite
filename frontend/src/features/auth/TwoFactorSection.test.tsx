import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '@/api/axiosInstance';
import { renderWithProviders } from '@/test/renderWithProviders';
import { TwoFactorSection } from './TwoFactorSection';

describe('TwoFactorSection', () => {
  afterEach(() => vi.restoreAllMocks());

  it('turns on with a code from the scanned key and shows the recovery codes', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { enabled: false, required: false, recoveryCodesLeft: 0 } });
    const post = vi.spyOn(http, 'post').mockImplementation(async (path: string) => ({
      data: path.endsWith('/setup') ? { secret: 'ABCDEFGH', uri: 'otpauth://totp/x?secret=ABCDEFGH' } : { recoveryCodes: ['AAAAA-BBBBB'] },
    }));
    renderWithProviders(<TwoFactorSection />, { role: 'USER' });

    fireEvent.click(await screen.findByRole('button', { name: 'Turn on' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(await within(dialog).findByLabelText('Code from your app'), { target: { value: '123456' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Continue' }));

    expect(await within(dialog).findByText('AAAAA-BBBBB')).toBeInTheDocument();
    expect(post).toHaveBeenLastCalledWith('/api/two-factor/enable', { code: '123456' });
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2));
  });

  it('offers staff new recovery codes but not turning it off', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { enabled: true, required: true, recoveryCodesLeft: 7 } });
    renderWithProviders(<TwoFactorSection />, { role: 'MODERATOR' });

    expect(await screen.findByRole('button', { name: 'New recovery codes' })).toBeInTheDocument();
    expect(screen.getByText(/Recovery codes left: 7/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Turn off' })).not.toBeInTheDocument();
  });
});
