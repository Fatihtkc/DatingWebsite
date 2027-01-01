import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen } from '@testing-library/react';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import { ChatContext, type ChatContextValue } from './chatContext';
import { ChatPanel } from './ChatPanel';

const chat: ChatContextValue = {
  connection: 'connected',
  lastError: null,
  acquire: () => () => {},
  subscribe: () => () => {},
  send: vi.fn(),
  onSendError: () => () => {},
};

const PROFILE = { id: 5, username: 'bob', firstName: 'Bob', lastName: 'Test', age: 30, images: [] };

function mockApi({ matched, messages }: { matched: boolean; messages: unknown[] }) {
  vi.spyOn(http, 'post').mockImplementation(async (url: string) => {
    if (url === '/api/conversations/5') return { data: 77 };
    throw new Error(`unexpected POST ${url}`);
  });
  vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/users/5') return { data: PROFILE };
    if (url === '/api/matches/with/5') return { data: matched };
    if (url === '/api/messages/77') return { data: page(messages) };
    throw new Error(`unexpected GET ${url}`);
  });
  vi.spyOn(http, 'put').mockResolvedValue({ data: undefined }); // F8: mark as read
}

function renderPanel() {
  return renderWithProviders(
    <ChatContext.Provider value={chat}>
      <ChatPanel otherUserId={5} />
    </ChatContext.Provider>,
    { role: Role.USER, userId: 1 },
  );
}

const message = (id: number, content: string, isImage: boolean) => ({ id, conversationId: 77, senderId: 5, content, sentAt: '2026-11-25T10:00:00', isImage, isRead: false });

describe('ChatPanel', () => {
  afterEach(() => vi.restoreAllMocks());

  it('is read-only after an unmatch: history is shown, the composer is not', async () => {
    mockApi({ matched: false, messages: [message(1, 'old message', false)] });
    renderPanel();

    expect(await screen.findByText('old message')).toBeInTheDocument();
    expect(await screen.findByText(/no longer matched with Bob/)).toBeInTheDocument();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('offers the composer while matched', async () => {
    mockApi({ matched: true, messages: [] });
    renderPanel();

    expect(await screen.findByRole('textbox')).toBeInTheDocument();
  });

  it('never loads a foreign URL sent as an "image" message (S6)', async () => {
    mockApi({ matched: true, messages: [message(2, 'https://tracker.example/pixel.gif', true)] });
    const { container } = renderPanel();

    expect(await screen.findByText('https://tracker.example/pixel.gif')).toBeInTheDocument();
    expect(container.querySelector('img[src*="tracker.example"]')).toBeNull();
  });
});
