import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { publicHttp } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { AuthContext } from '@/features/auth/authContext';
import { LoginPage } from './LoginPage';

const signIn = vi.fn();
const session = { id: 3, username: 'oscar@example.test', token: 'access', role: 'MODERATOR' };

function renderLogin() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={{ state: { status: 'anonymous', expired: false }, signIn, signOut: vi.fn(), retry: vi.fn() }}>
        <MemoryRouter>
          <LoginPage />
        </MemoryRouter>
      </AuthContext.Provider>
    </QueryClientProvider>,
  );
  fireEvent.change(screen.getByLabelText('Email address'), { target: { value: 'oscar@example.test' } });
  fireEvent.change(screen.getByLabelText('Password'), { target: { value: 'Password12345' } });
  fireEvent.click(screen.getByRole('button', { name: 'Log in' }));
}

async function enterCode(code: string) {
  fireEvent.change(await screen.findByLabelText(/^Code from/), { target: { value: code } });
  fireEvent.click(screen.getByRole('button', { name: 'Continue' }));
}

/** Answers per path, in order. */
function backend(answers: Record<string, unknown[]>) {
  return vi.spyOn(publicHttp, 'post').mockImplementation(async (path: string) => {
    const next = answers[path]?.shift();
    if (next instanceof Error) throw next;
    return { data: next };
  });
}

describe('login with a second step', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    signIn.mockReset();
  });

  it('asks for the code, keeps the form after a wrong one and signs in with the right one', async () => {
    const post = backend({
      '/api/auth/login': [{ challenge: 'c1', step: 'TOTP' }],
      '/api/auth/login/verify': [new ApiError({ kind: 'http', status: 400, code: 'INVALID_CODE', message: 'x' }), session],
    });
    renderLogin();

    await enterCode('000000');
    expect(await screen.findByText(/That code is not right/)).toBeInTheDocument();
    expect(signIn).not.toHaveBeenCalled();

    await enterCode('ABCDE-FGHJK');
    await waitFor(() => expect(signIn).toHaveBeenCalledOnce());
    expect(post).toHaveBeenLastCalledWith('/api/auth/login/verify', { challenge: 'c1', code: 'ABCDE-FGHJK' }, { signal: undefined });
  });

  it('lets staff set it up and signs in only after the recovery codes were shown', async () => {
    backend({
      '/api/auth/login': [{ challenge: 'c1', step: 'TOTP_SETUP' }],
      '/api/auth/login/setup': [{ secret: 'ABCDEFGH', uri: 'otpauth://totp/SoulM:oscar?secret=ABCDEFGH&issuer=SoulM' }],
      '/api/auth/login/verify': [{ ...session, recoveryCodes: ['AAAAA-BBBBB', 'CCCCC-DDDDD'] }],
    });
    renderLogin();

    expect(await screen.findByAltText('QR code for your authenticator app')).toBeInTheDocument();
    expect(screen.getByText('ABCD EFGH')).toBeInTheDocument();
    await enterCode('123456');
    expect(await screen.findByText('CCCCC-DDDDD')).toBeInTheDocument();
    expect(signIn).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'I saved them' }));
    expect(signIn).toHaveBeenCalledOnce();
  });

  it('goes back to the password when the login expired', async () => {
    backend({
      '/api/auth/login': [{ challenge: 'c1', step: 'EMAIL_CODE' }],
      '/api/auth/login/verify': [new ApiError({ kind: 'http', status: 401, code: 'LOGIN_EXPIRED', message: 'x' })],
    });
    renderLogin();

    await enterCode('123456');
    expect(await screen.findByText(/That login expired/)).toBeInTheDocument();
    expect(screen.getByLabelText('Password')).toBeInTheDocument();
  });
});
