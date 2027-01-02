import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { VerificationCard } from './VerificationCard';
import type { Verification } from './verificationApi';

const NONE: Verification = { verified: false, status: null, pose: null, expiresAt: null, rejectionReason: null };
const STARTED: Verification = { ...NONE, status: 'STARTED', pose: 'TOUCH_EAR', expiresAt: '2027-01-02T12:15:00' };
const SELFIE = new File(['x'], 'me.jpg', { type: 'image/jpeg' });

/** jsdom has no camera, so these tests take the file fallback. */
describe('VerificationCard', () => {
  afterEach(() => vi.restoreAllMocks());

  function show(state: Verification) {
    URL.createObjectURL = vi.fn(() => 'blob:selfie');
    URL.revokeObjectURL = vi.fn();
    vi.spyOn(http, 'get').mockResolvedValue({ data: state });
    renderWithProviders(<VerificationCard />, { role: Role.USER, userId: 3 });
  }

  it('gives a pose, sends the selfie and then waits for a moderator', async () => {
    show(NONE);
    const post = vi.spyOn(http, 'post').mockImplementation(async (url: string) => ({ data: url.endsWith('/selfie') ? { ...NONE, status: 'PENDING' } : STARTED }));

    await userEvent.click(await screen.findByRole('button', { name: 'Verify my profile' }));
    expect(await screen.findByText(/Touch one of your ears/)).toBeInTheDocument();
    await userEvent.upload(screen.getByLabelText('Choose a photo'), SELFIE);
    await userEvent.click(screen.getByRole('button', { name: 'Send this selfie' }));

    expect(await screen.findByText('Under review')).toBeInTheDocument();
    expect(post).toHaveBeenLastCalledWith('/api/users/me/verification/selfie', expect.any(FormData), expect.anything());
  });

  it('starts over when the pose is too old', async () => {
    show(STARTED);
    vi.spyOn(http, 'post').mockRejectedValue(
      new ApiError({ kind: 'http', status: 409, code: 'VERIFICATION_NOT_STARTED', message: 'Your time for this pose is over. Start again to get a new one.' }),
    );

    await userEvent.upload(await screen.findByLabelText('Choose a photo'), SELFIE);
    await userEvent.click(screen.getByRole('button', { name: 'Send this selfie' }));

    expect(await screen.findByRole('button', { name: 'Verify my profile' })).toBeInTheDocument();
    expect(screen.getByText(/Your time for this pose is over/)).toBeInTheDocument();
  });

  it('says why the last selfie was refused', async () => {
    show({ ...NONE, status: 'REJECTED', rejectionReason: 'FACE_NOT_VISIBLE' });
    await waitFor(() => expect(screen.getByText(/Your face wasn.t clearly visible/)).toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Verify my profile' })).toBeInTheDocument();
  });

  it('shows the badge once verified', async () => {
    show({ ...NONE, verified: true, status: 'APPROVED' });
    expect(await screen.findByText('Verified')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
