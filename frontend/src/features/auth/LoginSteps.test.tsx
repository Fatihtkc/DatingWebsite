import { StrictMode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/react';
import { publicHttp } from '@/api/axiosInstance';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { LoginSteps } from './LoginSteps';

describe('LoginSteps', () => {
  afterEach(() => vi.restoreAllMocks());

  it('asks for one key only, also when React mounts the step twice', async () => {
    const post = vi.spyOn(publicHttp, 'post').mockResolvedValue({ data: { secret: 'ABCDEFGH', uri: 'otpauth://totp/x' } });
    renderWithProviders(
      <StrictMode>
        <LoginSteps challenge={{ challenge: 'c1', step: 'TOTP_SETUP' }} onSignedIn={vi.fn()} onRestart={vi.fn()} />
      </StrictMode>,
      { role: Role.MANAGER },
    );

    expect(await screen.findByLabelText('Code from your app')).toBeInTheDocument();
    expect(post).toHaveBeenCalledTimes(1);
  });
});
