import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import type { ChatMessage } from '@/types/social';
import { ChatContext, type ChatContextValue } from './chatContext';
import { ChatPanel } from './ChatPanel';

/** V14: a member reports a photo they received in a chat (chat photos are not screened with manual moderation). */

const PROFILE = { id: 5, username: 'bob', firstName: 'Bob', lastName: 'Test', age: 30, images: [] };
const ME = 1;

const chat: ChatContextValue = {
  connection: 'connected',
  lastError: null,
  acquire: () => () => {},
  subscribe: () => () => {},
  send: () => {},
  onSendError: () => () => {},
};

const photo = (id: number, senderId: number): ChatMessage => ({
  id,
  conversationId: 77,
  senderId,
  content: `/uploads/0000000${id}-0000-4000-8000-000000000000.png`,
  sentAt: '2026-12-21T10:00:00',
  isImage: true,
  isRead: true,
});

function mockApi(messages: ChatMessage[], report: () => Promise<unknown> = async () => ({ data: {} })) {
  const post = vi.spyOn(http, 'post').mockImplementation(async (url: string) => {
    if (url === '/api/conversations/5') return { data: 77 };
    if (url === '/api/complaints/chat-photo') return report();
    throw new Error(`unexpected POST ${url}`);
  });
  vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/users/5') return { data: PROFILE };
    if (url === '/api/matches/with/5') return { data: true };
    if (url === '/api/messages/77') return { data: page(messages) };
    throw new Error(`unexpected GET ${url}`);
  });
  vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
  return { post };
}

function renderPanel() {
  return renderWithProviders(
    <ChatContext.Provider value={chat}>
      <ChatPanel otherUserId={5} />
    </ChatContext.Provider>,
    { role: Role.USER, userId: ME },
  );
}

describe('reporting a chat photo (V14)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('offers a report only for photos from the other member', async () => {
    mockApi([photo(2, ME), photo(3, 5)]);
    renderPanel();

    expect(await screen.findAllByRole('button', { name: 'Report photo' })).toHaveLength(1);
  });

  it('sends the report with an optional reason and thanks the member', async () => {
    const { post } = mockApi([photo(3, 5)]);
    renderPanel();

    await userEvent.click(await screen.findByRole('button', { name: 'Report photo' }));
    const dialog = screen.getByRole('dialog', { name: 'Report this photo' });
    await userEvent.type(within(dialog).getByLabelText(/What is wrong with it/), 'Not okay');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Report photo' }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/api/complaints/chat-photo', { conversationId: 77, messageId: 3, reason: 'Not okay' }, expect.anything()),
    );
    expect(await within(dialog).findByText('Thank you. A moderator will look at this photo.')).toBeInTheDocument();
  });

  it("shows the server's reason when the photo was already reported", async () => {
    mockApi([photo(3, 5)], async () => {
      throw new ApiError({ kind: 'http', status: 409, code: 'CONFLICT', message: 'You have already reported this photo.' });
    });
    renderPanel();

    await userEvent.click(await screen.findByRole('button', { name: 'Report photo' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Report photo' }));

    expect(await screen.findByText('You have already reported this photo.')).toBeInTheDocument();
  });
});
