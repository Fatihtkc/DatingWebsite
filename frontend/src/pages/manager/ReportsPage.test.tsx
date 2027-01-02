import { afterEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { ReportsPage } from './ReportsPage';
import { StaffActionsPage } from './StaffActionsPage';

const ACTIVITY = {
  days: 30,
  from: '2027-01-01',
  activeMembers: 40,
  current: { signUps: 6, likes: 30, matches: 0, messages: 4 },
  previous: { signUps: 3, likes: 30, matches: 0, messages: 8 },
  daily: [
    { date: '2027-01-01', signUps: 2, likes: 10, matches: 0, messages: 1 },
    { date: '2027-01-02', signUps: 4, likes: 20, matches: 0, messages: 3 },
  ],
};
const TEAM = {
  days: 30,
  queues: [
    { type: 'MEMBERS', waiting: 3, oldestSince: '2026-12-30T10:00:00', medianMinutes: 90 },
    { type: 'PHOTOS', waiting: 0, oldestSince: null, medianMinutes: null },
  ],
  staff: [{ type: 'MODERATOR', id: 2, name: 'Oscar Moderator', members: 5, photos: 1, verifications: 0, complaints: 0, appeals: 0, total: 6 }],
};

describe('manager reports', () => {
  afterEach(() => vi.restoreAllMocks());

  it('compares the period with the one before, shows a day on pointing and asks again for another period', async () => {
    const get = vi.spyOn(http, 'get').mockImplementation(async (url: string) => ({ data: url.endsWith('team') ? TEAM : ACTIVITY }));
    const { container } = renderWithProviders(<ReportsPage />, { role: Role.MANAGER, userId: 1 });

    expect(await screen.findByText('100% more than before')).toBeInTheDocument();
    expect(screen.getByText('50% fewer than before')).toBeInTheDocument();
    expect(screen.getByText('none in the period before')).toBeInTheDocument();
    expect(within(screen.getByRole('region', { name: 'Queues' })).getByText('2 hours')).toBeInTheDocument();
    expect(screen.getByRole('rowheader', { name: /Oscar Moderator \(moderator #2\)/ })).toBeInTheDocument();

    const bars = container.querySelector('.day-chart__bars')!;
    vi.spyOn(bars, 'getBoundingClientRect').mockReturnValue(new DOMRect(0, 0, 100, 50));
    fireEvent(bars, new MouseEvent('pointermove', { clientX: 90, bubbles: true }));
    expect(container.querySelector('.day-chart__tip strong')).toHaveTextContent('4');

    await userEvent.click(screen.getByRole('button', { name: '90 days' }));
    await waitFor(() => expect(get).toHaveBeenCalledWith('/api/stats/activity', expect.objectContaining({ params: { days: 90 } })));
  });

  it('lists what managers did, and what the server did itself', async () => {
    const entry = { id: 1, action: 'HIRED', targetType: 'MANAGER', targetId: 1, targetName: 'Bea Boss', actorId: null, actorName: null, doneAt: '2027-01-02T10:00:00' };
    vi.spyOn(http, 'get').mockResolvedValue({
      data: page([{ ...entry, id: 2, action: 'TWO_FACTOR_RESET', targetType: 'USER', targetId: 7, targetName: null, actorId: 1, actorName: 'Bea Boss' }, entry]),
    });
    renderWithProviders(<StaffActionsPage />, { role: Role.MANAGER, userId: 1 });

    expect(await screen.findByText(/\(member #7\)/)).toBeInTheDocument();
    expect(screen.getByText(/By Bea Boss \(#1\)/)).toBeInTheDocument();
    expect(screen.getByText(/By the server/)).toBeInTheDocument();
  });
});
