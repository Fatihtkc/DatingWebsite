import { afterEach, describe, expect, it, vi } from 'vitest';
import { screen, within } from '@testing-library/react';
import { http } from '@/api/axiosInstance';
import { page, renderWithProviders } from '@/test/renderWithProviders';
import { Role } from '@/types/enums';
import type { ConversationSummary } from '@/types/social';
import { ConversationsPage } from './ConversationsPage';

const person = (id: number, firstName: string) => ({ id, username: firstName.toLowerCase(), firstName, lastName: 'Test', age: 30, images: [] });

const conversation = (id: number, other: ReturnType<typeof person>, extra: Partial<ConversationSummary>): ConversationSummary => ({
  id,
  otherUser: other as unknown as ConversationSummary['otherUser'], // only the fields the list shows
  lastMessage: null,
  lastMessageAt: null,
  unreadCount: 0,
  matched: true,
  ...extra,
});

function mockApi(conversations: ConversationSummary[], matches: unknown[]) {
  vi.spyOn(http, 'get').mockImplementation(async (url: string) => {
    if (url === '/api/conversations') return { data: page(conversations) };
    if (url === '/api/matches') return { data: page(matches) };
    throw new Error(`unexpected GET ${url}`);
  });
}

describe('ConversationsPage (F8)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists conversations with preview, unread count and the read-only state, then matches not written to yet', async () => {
    const ayla = person(2, 'Ayla');
    const deniz = person(3, 'Deniz');
    const kerem = person(4, 'Kerem');
    mockApi(
      [
        conversation(10, ayla, { unreadCount: 3, lastMessage: { id: 9, senderId: 2, preview: 'See you at eight?', isImage: false, sentAt: '2026-11-25T10:00:00' } }),
        conversation(11, deniz, { matched: false, lastMessage: { id: 8, senderId: 1, preview: '', isImage: true, sentAt: '2026-11-24T10:00:00' } }),
      ],
      [
        { id: 1, user: ayla, matchedAt: '2026-11-20T10:00:00' },
        { id: 2, user: kerem, matchedAt: '2026-11-21T10:00:00' },
      ],
    );
    renderWithProviders(<ConversationsPage />, { role: Role.USER, userId: 1 });

    const list = await screen.findByRole('list', { name: 'Conversations' });
    const ayaEntry = within(list).getByRole('link', { name: 'Ayla, 3 unread' });
    expect(ayaEntry).toHaveTextContent('See you at eight?');
    const denizEntry = within(list).getByRole('link', { name: 'Deniz' });
    expect(denizEntry).toHaveTextContent('You: Photo');
    expect(denizEntry).toHaveTextContent('Read-only');

    const newMatches = screen.getByRole('list', { name: 'New matches' });
    expect(within(newMatches).getByRole('link', { name: 'Kerem' })).toBeInTheDocument();
    expect(within(newMatches).queryByText('Ayla')).not.toBeInTheDocument();
  });

  it('explains what to do when there is no one to message', async () => {
    mockApi([], []);
    renderWithProviders(<ConversationsPage />, { role: Role.USER, userId: 1 });

    expect(await screen.findByText('No one to message yet')).toBeInTheDocument();
  });
});
