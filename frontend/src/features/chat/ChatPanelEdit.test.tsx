import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import type { ChatMessage, SendMessageRequest } from '@/types/social';
import { ChatContext, type ChatContextValue } from './chatContext';
import { parseConversationFrame, type MessageHandler } from './chatSocket';
import { ChatPanel } from './ChatPanel';

/** V15 in the chat view: editing and deleting my own messages, live changes from the other member, and emoji. */

const PROFILE = { id: 5, username: 'bob', firstName: 'Bob', lastName: 'Test', age: 30, images: [] };
const ME = 1;

function fakeChat() {
  const handlers: { message?: MessageHandler } = {};
  const sent: SendMessageRequest[] = [];
  const value: ChatContextValue = {
    connection: 'connected',
    lastError: null,
    acquire: () => () => {},
    subscribe: (_id, onMessage) => {
      handlers.message = onMessage;
      return () => {};
    },
    send: (request) => {
      sent.push(request);
    },
    onSendError: () => () => {},
  };
  return { value, handlers, sent };
}

const msg = (id: number, senderId: number, content: string, extra: Partial<ChatMessage> = {}): ChatMessage => ({
  id,
  conversationId: 77,
  senderId,
  content,
  sentAt: '2026-12-22T10:00:00',
  isImage: false,
  isRead: false,
  ...extra,
});

function mockApi(messages: ChatMessage[]) {
  vi.spyOn(http, 'post').mockImplementation(async (url: string) => {
    if (url === '/api/conversations/5') return { data: 77 };
    throw new Error(`unexpected POST ${url}`);
  });
  vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/users/5') return { data: PROFILE };
    if (url === '/api/matches/with/5') return { data: true };
    if (url === '/api/messages/77') return { data: page(messages) };
    throw new Error(`unexpected GET ${url}`);
  });
  const put = vi.spyOn(http, 'put').mockImplementation(async (url: string, body?: unknown) => {
    const match = /^\/api\/messages\/(\d+)$/.exec(url);
    if (match) {
      const id = Number(match[1]);
      const content = (body as { content: string }).content;
      return { data: msg(id, ME, content, { editedAt: '2026-12-22T10:05:00' }) };
    }
    return { data: undefined };
  });
  const del = vi.spyOn(http, 'delete').mockResolvedValue({ data: undefined });
  return { put, del };
}

function renderPanel(chat: ChatContextValue) {
  return renderWithProviders(
    <ChatContext.Provider value={chat}>
      <ChatPanel otherUserId={5} />
    </ChatContext.Provider>,
    { role: Role.USER, userId: ME },
  );
}

async function openOptionsOf(text: string) {
  const bubble = (await screen.findByText(text)).closest('li');
  if (!bubble) throw new Error(`no bubble for ${text}`);
  await userEvent.click(within(bubble).getByRole('button', { name: 'Message options' }));
  return bubble;
}

describe('ChatPanel: editing and deleting (V15)', () => {
  beforeEach(() => window.localStorage.clear());
  afterEach(() => vi.restoreAllMocks());

  it('edits my message in the composer and shows it as edited', async () => {
    const { put } = mockApi([msg(1, ME, 'See you at 7')]);
    renderPanel(fakeChat().value);

    const bubble = await openOptionsOf('See you at 7');
    await userEvent.click(within(bubble).getByRole('button', { name: 'Edit' }));

    const box = screen.getByRole('textbox', { name: /Message to Bob/ });
    expect(box).toHaveValue('See you at 7');
    expect(screen.getByText('Editing your message')).toBeInTheDocument();
    await userEvent.clear(box);
    await userEvent.type(box, 'See you at 8');
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(put).toHaveBeenCalledWith('/api/messages/1', { content: 'See you at 8' }, expect.anything()));
    expect(await screen.findByText('See you at 8')).toBeInTheDocument();
    expect(screen.queryByText('See you at 7')).not.toBeInTheDocument();
    expect(screen.getByText(/Edited/)).toBeInTheDocument();
    expect(screen.queryByText('Editing your message')).not.toBeInTheDocument();
  });

  it('cancels an edit with Escape and leaves the message as it was', async () => {
    const { put } = mockApi([msg(1, ME, 'Original')]);
    renderPanel(fakeChat().value);

    const bubble = await openOptionsOf('Original');
    await userEvent.click(within(bubble).getByRole('button', { name: 'Edit' }));
    await userEvent.type(screen.getByRole('textbox', { name: /Message to Bob/ }), ' changed{Escape}');

    expect(screen.queryByText('Editing your message')).not.toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /Message to Bob/ })).toHaveValue('');
    expect(put).not.toHaveBeenCalledWith('/api/messages/1', expect.anything(), expect.anything());
  });

  it('deletes my message after a confirmation; only its place remains', async () => {
    const { del } = mockApi([msg(1, ME, 'Too much')]);
    renderPanel(fakeChat().value);

    const bubble = await openOptionsOf('Too much');
    await userEvent.click(within(bubble).getByRole('button', { name: 'Delete' }));
    const dialog = await screen.findByRole('dialog', { name: 'Delete this message?' });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Delete' }));

    await waitFor(() => expect(del).toHaveBeenCalledWith('/api/messages/1', expect.anything()));
    expect(await screen.findByText('This message was deleted')).toBeInTheDocument();
    expect(screen.queryByText('Too much')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Message options' })).not.toBeInTheDocument();
  });

  it("offers no options on the other member's messages or on deleted ones, and no edit for a photo", async () => {
    mockApi([
      msg(1, 5, 'from Bob'),
      msg(2, ME, '', { deleted: true }),
      msg(3, ME, '/uploads/00000000-0000-4000-8000-000000000001.jpg', { isImage: true }),
    ]);
    renderPanel(fakeChat().value);

    await screen.findByText('from Bob');
    const options = screen.getAllByRole('button', { name: 'Message options' });
    expect(options).toHaveLength(1); // the photo only
    await userEvent.click(options[0]!);
    expect(screen.queryByRole('button', { name: 'Edit' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete' })).toBeInTheDocument();
  });

  it("shows the other member's edit and delete as they happen (socket frames)", async () => {
    mockApi([msg(1, 5, 'Hi there'), msg(2, 5, 'Oops')]);
    const chat = fakeChat();
    renderPanel(chat.value);
    await screen.findByText('Oops');

    const updated = parseConversationFrame(
      JSON.stringify({ type: 'MESSAGE_UPDATED', conversationId: 77, message: msg(1, 5, 'Hi there!', { editedAt: '2026-12-22T10:01:00' }) }),
      77,
    );
    const deleted = parseConversationFrame(
      JSON.stringify({ type: 'MESSAGE_DELETED', conversationId: 77, messageId: 2, message: msg(2, 5, '', { deleted: true }) }),
      77,
    );
    if (updated?.kind !== 'message' || deleted?.kind !== 'message') throw new Error('frames not recognised');
    act(() => {
      chat.handlers.message?.(updated.message);
      chat.handlers.message?.(deleted.message);
    });

    expect(await screen.findByText('Hi there!')).toBeInTheDocument();
    expect(screen.getByText('This message was deleted')).toBeInTheDocument();
    expect(screen.queryByText('Oops')).not.toBeInTheDocument();
  });
});

describe('ChatPanel: emoji', () => {
  beforeEach(() => window.localStorage.clear());
  afterEach(() => vi.restoreAllMocks());

  it('adds the chosen emoji where the caret is and sends it like any text', async () => {
    mockApi([]);
    const chat = fakeChat();
    renderPanel(chat.value);

    const box = await screen.findByRole('textbox', { name: /Message to Bob/ });
    await userEvent.type(box, 'Hello ');
    await userEvent.click(screen.getByRole('button', { name: 'Add emoji' }));
    await userEvent.type(screen.getByRole('searchbox', { name: 'Search emoji' }), 'red heart');
    await userEvent.click(await screen.findByRole('button', { name: 'red heart' }, { timeout: 5000 }));

    expect(box).toHaveValue('Hello \u2764\uFE0F');
    await userEvent.click(screen.getByRole('button', { name: 'Send' }));
    expect(chat.sent.at(-1)).toMatchObject({ conversationId: 77, content: 'Hello \u2764\uFE0F', isImage: false });

    // Remembered as recently used.
    expect(JSON.parse(window.localStorage.getItem('soulm.emoji.recent') ?? '[]')).toEqual(['\u2764\uFE0F']);
  });

  it('closes with Escape and gives the focus back to its button', async () => {
    mockApi([]);
    renderPanel(fakeChat().value);

    const toggle = await screen.findByRole('button', { name: 'Add emoji' });
    await userEvent.click(toggle);
    expect(screen.getByRole('dialog', { name: 'Emoji' })).toBeInTheDocument();
    await userEvent.keyboard('{Escape}');

    expect(screen.queryByRole('dialog', { name: 'Emoji' })).not.toBeInTheDocument();
    expect(toggle).toHaveFocus();
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
  });
});
