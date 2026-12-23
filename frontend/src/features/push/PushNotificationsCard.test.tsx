import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { ApiError } from '@/api/errors';

const push = vi.hoisted(() => ({
  availability: 'available' as 'unconfigured' | 'unsupported' | 'available',
  permission: 'default' as NotificationPermission,
  owner: null as string | null,
  enablePush: vi.fn(async () => 'granted' as NotificationPermission),
  disablePush: vi.fn(async () => undefined),
}));

vi.mock('./webPush', () => ({
  detectPushAvailability: async () => push.availability,
  notificationPermission: () => push.permission,
  pushOwner: () => push.owner,
  enablePush: push.enablePush,
  disablePush: push.disablePush,
}));

import { PushNotificationsCard } from './PushNotificationsCard';

function renderCard(compact = false) {
  return renderWithProviders(<PushNotificationsCard compact={compact} />, { role: Role.USER, userId: 7 });
}

describe('PushNotificationsCard', () => {
  afterEach(() => {
    vi.clearAllMocks();
    push.availability = 'available';
    push.permission = 'default';
    push.owner = null;
  });

  it('asks for permission only when the member clicks', async () => {
    push.enablePush.mockImplementationOnce(async () => {
      push.permission = 'granted';
      push.owner = '7';
      return 'granted';
    });
    renderCard();

    const button = await screen.findByRole('button', { name: 'Turn on notifications' });
    expect(push.enablePush).not.toHaveBeenCalled();
    await userEvent.click(button);

    expect(push.enablePush).toHaveBeenCalledWith(7);
    expect(await screen.findByRole('button', { name: 'Turn off on this device' })).toBeInTheDocument();
  });

  it("shows the server's reason when SoulM refuses the registration, and a general text for browser failures", async () => {
    push.enablePush.mockRejectedValueOnce(new ApiError({ kind: 'http', status: 429, code: 'TOO_MANY_REQUESTS', message: 'Too many requests. Try again later.' }));
    renderCard();
    await userEvent.click(await screen.findByRole('button', { name: 'Turn on notifications' }));
    expect(await screen.findByText('Too many requests. Try again later.')).toBeInTheDocument();

    push.enablePush.mockRejectedValueOnce(new Error('AbortError: Registration failed - push service error'));
    await userEvent.click(screen.getByRole('button', { name: 'Turn on notifications' }));
    expect(await screen.findByText(/couldn.t turn on notifications for this browser/)).toBeInTheDocument();
    expect(screen.queryByText(/push service error/)).not.toBeInTheDocument();
  });

  it('explains a blocked site without offering a button that cannot work', async () => {
    push.permission = 'denied';
    renderCard();
    expect(await screen.findByText(/blocked for this site/)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('explains an unsupported browser', async () => {
    push.availability = 'unsupported';
    renderCard();
    expect(await screen.findByText(/can.t show SoulM notifications/)).toBeInTheDocument();
  });

  it('shows nothing when push is not configured for this deployment', async () => {
    push.availability = 'unconfigured';
    const { container } = renderCard();
    await waitFor(() => expect(container).toBeEmptyDOMElement());
  });

  it('turns it off on this device', async () => {
    push.permission = 'granted';
    push.owner = '7';
    renderCard();
    await userEvent.click(await screen.findByRole('button', { name: 'Turn off on this device' }));
    expect(push.disablePush).toHaveBeenCalled();
  });

  it('the compact prompt appears only while it can be turned on', async () => {
    push.permission = 'granted';
    push.owner = '7';
    const { container } = renderCard(true);
    await waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
