import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { publicHttp } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { LoginPage } from '@/pages/auth/LoginPage';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';

const banned = new ApiError({ kind: 'http', status: 403, code: 'ACCOUNT_BANNED', message: 'x', reason: 'SPAM' });

describe('ban appeal on the login page', () => {
  afterEach(() => vi.restoreAllMocks());

  async function logIn() {
    await userEvent.type(screen.getByLabelText('Email address'), 'ada@example.test');
    await userEvent.type(screen.getByLabelText('Password'), 'Password12345');
    await userEvent.click(screen.getByRole('button', { name: 'Log in' }));
  }

  it('appears only after a login refused because of a ban, and sends the appeal with the login', async () => {
    const post = vi.spyOn(publicHttp, 'post').mockImplementation(async (url: string) => {
      if (url.endsWith('/login')) throw banned;
      return { data: undefined };
    });
    renderWithProviders(<LoginPage />, { role: Role.USER });
    expect(screen.queryByLabelText('Your message')).not.toBeInTheDocument();

    await logIn();
    await userEvent.type(await screen.findByLabelText('Your message'), ' It was not me ');
    await userEvent.click(screen.getByRole('button', { name: 'Send the appeal' }));

    expect(await screen.findByText(/email you the decision/)).toBeInTheDocument();
    expect(post).toHaveBeenLastCalledWith(
      '/api/auth/appeal',
      { email: 'ada@example.test', password: 'Password12345', message: 'It was not me' },
      expect.anything(),
    );
  });

  it('says so when the ban was appealed already', async () => {
    vi.spyOn(publicHttp, 'post').mockImplementation(async (url: string) => {
      throw url.endsWith('/login') ? banned : new ApiError({ kind: 'http', status: 409, code: 'ALREADY_APPEALED', message: 'You have already appealed this suspension.' });
    });
    renderWithProviders(<LoginPage />, { role: Role.USER });
    await logIn();
    await userEvent.type(await screen.findByLabelText('Your message'), 'Please');
    await userEvent.click(screen.getByRole('button', { name: 'Send the appeal' }));
    await waitFor(() => expect(screen.getByText('You have already appealed this suspension.')).toBeInTheDocument());
  });
});
