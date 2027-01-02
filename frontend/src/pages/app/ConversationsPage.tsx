import { Link, NavLink, useParams } from 'react-router';
import { EmptyState, ErrorState, ListSkeleton, LoadMore } from '@/components/common/StateViews';
import { ProfileImage } from '@/components/common/ProfileImage';
import { useAuth } from '@/features/auth/useAuth';
import { ChatPanel } from '@/features/chat/ChatPanel';
import { approvedImages } from '@/features/media/images';
import { useMatchesQuery } from '@/features/matches/useMatchesQuery';
import { useConversationsQuery } from '@/features/messages/useConversations';
import { usePageTitle } from '@/hooks/usePageTitle';
import { t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { ConversationSummary } from '@/types/social';
import { cx } from '@/utils/cx';
import { displayName, formatMessageTime } from '@/utils/format';

function preview(conversation: ConversationSummary, myId: number | null): string {
  const last = conversation.lastMessage;
  if (!last) return t('No messages yet');
  const text = last.deleted ? t('Message deleted') : last.isImage ? t('Photo') : last.preview;
  return last.senderId === myId ? t('You: {text}', { text }) : text;
}

/**
 * Messages (F8): the conversations from GET /api/conversations, newest activity first, with a preview and the
 * unread count; below them the matches you have not written to yet (a conversation is created when one is
 * opened). Read-only conversations (after an unmatch) are listed and marked.
 */
export function ConversationsPage() {
  usePageTitle(t('Messages'));
  const { state } = useAuth();
  const myId = state.status === 'authenticated' ? state.session.userId : null;
  const { userId } = useParams();
  const otherUserId = userId !== undefined && /^\d+$/.test(userId) ? Number(userId) : null;
  const conversations = useConversationsQuery();
  const matches = useMatchesQuery();
  const items = conversations.data?.pages.flatMap((page) => page.content) ?? [];
  const withConversation = new Set(items.map((item) => item.otherUser.id));
  const newMatches = (matches.data?.pages.flatMap((page) => page.content) ?? []).filter((match) => !withConversation.has(match.user.id));
  const nothing = conversations.isSuccess && matches.isSuccess && items.length === 0 && newMatches.length === 0;

  return (
    <div className={cx('container', 'chat-layout', otherUserId !== null && 'chat-layout--open', nothing && otherUserId === null && 'chat-layout--empty')}>
      <aside className="chat-list" aria-label={t('Your conversations')}>
        <h1 className="page__title">{t('Messages')}</h1>
        {conversations.isPending || matches.isPending ? (
          <ListSkeleton label={t('Loading')} />
        ) : conversations.isError ? (
          <ErrorState error={conversations.error} onRetry={() => void conversations.refetch()} fallback={t("We couldn't load your conversations.")} />
        ) : nothing ? (
          <EmptyState
            title={t('No one to message yet')}
            action={
              <Link to={APP_ROUTES.discover} className="btn btn--primary">
                {t('Go to Discover')}
              </Link>
            }
          >
            {t('You can message people once you have matched.')}
          </EmptyState>
        ) : (
          <>
            {items.length > 0 && (
              <ul className="chat-list__items" aria-label={t('Conversations')}>
                {items.map((conversation) => {
                  const name = displayName(conversation.otherUser);
                  const unread = conversation.unreadCount;
                  return (
                    <li key={conversation.id}>
                      <NavLink
                        to={APP_ROUTES.conversation(conversation.otherUser.id)}
                        className={({ isActive }) => cx('chat-list__item', unread > 0 && 'chat-list__item--unread', isActive && 'is-active')}
                        aria-label={unread > 0 ? t('{name}, {unread} unread', { name, unread }) : name}
                      >
                        <span className="chat__avatar">
                          <ProfileImage src={approvedImages(conversation.otherUser.images)[0]?.imageUrl} alt="" initial={name} />
                        </span>
                        <span className="chat-list__text">
                          <span className="chat-list__name">
                            {name}
                            {!conversation.matched &&  <span className="badge chat-list__flag">{t('Read-only')}</span>}
                          </span>
                          <span className="chat-list__preview">{preview(conversation, myId)}</span>
                        </span>
                        <span className="chat-list__meta">
                          {conversation.lastMessage && <span className="chat-list__time">{formatMessageTime(conversation.lastMessage.sentAt)}</span>}
                          {unread > 0 && (
                            <span className="count" aria-hidden="true">
                              {unread > 99 ? '99+' : unread}
                            </span>
                          )}
                        </span>
                      </NavLink>
                    </li>
                  );
                })}
              </ul>
            )}
            <LoadMore hasMore={conversations.hasNextPage} loading={conversations.isFetchingNextPage} onClick={() => void conversations.fetchNextPage()} />

            {newMatches.length > 0 && (
              <>
                <h2 className="chat-list__heading">{t('New matches')}</h2>
                <ul className="chat-list__items" aria-label={t('New matches')}>
                  {newMatches.map((match) => {
                    const name = displayName(match.user);
                    return (
                      <li key={match.id}>
                        <NavLink to={APP_ROUTES.conversation(match.user.id)} className={({ isActive }) => cx('chat-list__item', isActive && 'is-active')}>
                          <span className="chat__avatar">
                            <ProfileImage src={approvedImages(match.user.images)[0]?.imageUrl} alt="" initial={name} />
                          </span>
                          <span>{name}</span>
                        </NavLink>
                      </li>
                    );
                  })}
                </ul>
                <LoadMore hasMore={matches.hasNextPage} loading={matches.isFetchingNextPage} onClick={() => void matches.fetchNextPage()} />
              </>
            )}
          </>
        )}
      </aside>

      <section className="chat-pane" aria-label={t('Conversation')}>
        {otherUserId !== null ? (
          <ChatPanel key={otherUserId} otherUserId={otherUserId} />
        ) : !nothing ? (
          <EmptyState title={t('Choose a conversation')}>{t('Pick someone from the list to start talking.')}</EmptyState>
        ) : null /* with nothing to show the list already explains what to do: one message, not two */}
      </section>
    </div>
  );
}
