import { afterEach, describe, expect, it, vi } from 'vitest';
import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { ApiError } from '@/api/errors';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import type { ChatError, ChatMessage, SendMessageRequest } from '@/types/social';
import { ChatContext, type ChatContextValue } from './chatContext';
import type { MessageHandler, ReadHandler, SendErrorHandler } from './chatSocket';
import { ChatPanel } from './ChatPanel';

/** F8 in the chat view: read state, read receipts, exact send failures and photos. */

const PROFILE = { id: 5, username: 'bob', firstName: 'Bob', lastName: 'Test', age: 30, images: [] };
const ME = 1;

function fakeChat() {
  const handlers: { message?: MessageHandler; read?: ReadHandler; error?: SendErrorHandler } = {};
  const sent: SendMessageRequest[] = [];
  const value: ChatContextValue = {
    connection: 'connected',
    lastError: null,
    acquire: () => () => {},
    subscribe: (_id, onMessage, _onClosed, onRead) => {
      handlers.message = onMessage;
      handlers.read = onRead;
      return () => {};
    },
    send: (request) => {
      sent.push(request);
    },
    onSendError: (handler) => {
      handlers.error = handler;
      return () => {};
    },
  };
  return { value, handlers, sent };
}

const msg = (id: number, senderId: number, content: string, isRead = false): ChatMessage => ({
  id,
  conversationId: 77,
  senderId,
  content,
  sentAt: '2026-11-25T10:00:00',
  isImage: false,
  isRead,
});

function mockApi(messages: ChatMessage[]) {
  const post = vi.spyOn(http, 'post').mockImplementation(async (url: string) => {
    if (url === '/api/conversations/5') return { data: 77 };
    throw new Error(`unexpected POST ${url}`);
  });
  vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/users/5') return { data: PROFILE };
    if (url === '/api/matches/with/5') return { data: true };
    if (url === '/api/messages/77') return { data: page(messages) };
    throw new Error(`unexpected GET ${url}`);
  });
  const put = vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
  return { post, put };
}

function renderPanel(chat: ChatContextValue) {
  return renderWithProviders(
    <ChatContext.Provider value={chat}>
      <ChatPanel otherUserId={5} />
    </ChatContext.Provider>,
    { role: Role.USER, userId: ME },
  );
}

describe('ChatPanel (F8)', () => {
  afterEach(() => vi.restoreAllMocks());

  it("marks the other member's messages as read while the conversation is open", async () => {
    const { put } = mockApi([msg(1, 5, 'hello')]);
    renderPanel(fakeChat().value);

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/conversations/77/read', null, expect.anything()));
    expect(put).toHaveBeenCalledTimes(1);
  });

  it('does not mark anything when only my own messages are there', async () => {
    const { put } = mockApi([msg(1, ME, 'mine')]);
    renderPanel(fakeChat().value);

    expect(await screen.findByText('mine')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('sends a client id with each message and fails exactly that message with the reason the server gave', async () => {
    mockApi([]);
    const chat = fakeChat();
    renderPanel(chat.value);

    await userEvent.type(await screen.findByRole('textbox'), 'are you there?{Enter}');
    expect(chat.sent).toHaveLength(1);
    const clientMessageId = chat.sent[0]?.clientMessageId ?? '';
    expect(clientMessageId).toMatch(/^[A-Za-z0-9_-]{1,64}$/);
    expect(await screen.findByText('Sending…')).toBeInTheDocument();

    const error: ChatError = { code: 'NOT_MATCHED', message: 'You are no longer matched, so this conversation is read-only.', clientMessageId };
    act(() => chat.handlers.error?.(error));

    expect(await screen.findByText('Not delivered')).toBeInTheDocument();
    expect(screen.getByText(error.message)).toBeInTheDocument();
  });

  it('settles a sent message by its client id, even when the text is the same twice', async () => {
    mockApi([]);
    const chat = fakeChat();
    renderPanel(chat.value);
    const box = await screen.findByRole('textbox');
    await userEvent.type(box, 'hi{Enter}');
    await userEvent.type(box, 'hi{Enter}');
    const [first, second] = chat.sent;

    act(() => chat.handlers.message?.({ ...msg(10, ME, 'hi'), clientMessageId: second?.clientMessageId }));

    await waitFor(() => expect(screen.getAllByText('Sending…')).toHaveLength(1));
    act(() => chat.handlers.error?.({ code: 'RATE_LIMITED', message: 'Too quick.', clientMessageId: first?.clientMessageId ?? null }));
    expect(await screen.findByText('Too quick.')).toBeInTheDocument();
  });

  it('shows "Seen" on my newest message the other member has read', async () => {
    mockApi([msg(1, ME, 'first', true), msg(2, ME, 'second')]);
    const chat = fakeChat();
    renderPanel(chat.value);

    expect(await screen.findByText('second')).toBeInTheDocument();
    expect(screen.getByText(/^Seen/).closest('li')).toHaveTextContent('first');

    act(() => chat.handlers.read?.({ readerId: 5, lastReadMessageId: 2 }));
    await waitFor(() => expect(screen.getByText(/^Seen/).closest('li')).toHaveTextContent('second'));
    // My own receipt (another tab of mine reading) changes nothing.
    act(() => chat.handlers.read?.({ readerId: ME, lastReadMessageId: 99 }));
    expect(screen.getAllByText(/^Seen/)).toHaveLength(1);
  });

  it('uploads a chosen photo and shows the server refusal when it is not accepted', async () => {
    const { post } = mockApi([]);
    post.mockImplementation(async (url: string) => {
      if (url === '/api/conversations/5') return { data: 77 };
      if (url === '/api/conversations/77/images') {
        throw new ApiError({ kind: 'http', status: 422, code: 'CONTENT_POLICY_VIOLATION', message: "This photo can't be sent in a chat." });
      }
      throw new Error(`unexpected POST ${url}`);
    });
    renderPanel(fakeChat().value);
    await screen.findByRole('textbox');

    const file = new File([new Uint8Array([1, 2, 3])], 'p.jpg', { type: 'image/jpeg' });
    fireEvent.change(screen.getByTestId('chat-photo-input'), { target: { files: [file] } });

    expect(await screen.findByText("This photo can't be sent in a chat.")).toBeInTheDocument();
    const call = post.mock.calls.find(([url]) => url === '/api/conversations/77/images');
    expect(call?.[1]).toBeInstanceOf(FormData);
    expect((call?.[1] as FormData).get('image')).toBe(file);
  });

  it('refuses other file types and large files before uploading', async () => {
    const { post } = mockApi([]);
    renderPanel(fakeChat().value);
    await screen.findByRole('textbox');
    const input = screen.getByTestId('chat-photo-input');

    fireEvent.change(input, { target: { files: [new File(['x'], 'a.gif', { type: 'image/gif' })] } });
    expect(await screen.findByText('Only JPG and PNG photos can be sent.')).toBeInTheDocument();

    const big = new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'big.jpg', { type: 'image/jpeg' });
    fireEvent.change(input, { target: { files: [big] } });
    expect(await screen.findByText('That photo is larger than 5 MB.')).toBeInTheDocument();

    expect(post.mock.calls.filter(([url]) => url === '/api/conversations/77/images')).toHaveLength(0);
  });
});

describe('ChatPanel: messages sent before the subscription', () => {
  afterEach(() => vi.restoreAllMocks());

  it('reloads the history once the topic is subscribed, so a message sent meanwhile is shown', async () => {
    // Found in Firefox: the history was read, the socket took ~2 s to open, and a message sent in between was
    // missing until a reload (the same gap opens after every reconnect).
    let history: ChatMessage[] = [];
    vi.spyOn(http, 'post').mockResolvedValue({ data: 77 });
    vi.spyOn(http, 'put').mockResolvedValue({ data: undefined });
    const get = vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
      if (url === '/api/users/5') return { data: PROFILE };
      if (url === '/api/matches/with/5') return { data: true };
      if (url === '/api/messages/77') return { data: page(history) };
      throw new Error(`unexpected GET ${url}`);
    });
    let subscribed: (() => void) | undefined;
    const chat: ChatContextValue = {
      ...fakeChat().value,
      subscribe: (_id, _onMessage, _onClosed, _onRead, onSubscribed) => {
        subscribed = onSubscribed;
        return () => {};
      },
    };
    renderPanel(chat);
    expect(await screen.findByText(/No messages yet/)).toBeInTheDocument();
    const historyReads = () => get.mock.calls.filter(([url]) => url === '/api/messages/77').length;
    const before = historyReads();

    history = [msg(9, 5, 'Sent while you were connecting')];
    expect(subscribed).toBeDefined();
    act(() => subscribed?.());

    expect(await screen.findByText('Sent while you were connecting')).toBeInTheDocument();
    expect(historyReads()).toBe(before + 1);
  });
});
