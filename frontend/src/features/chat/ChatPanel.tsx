import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ChangeEvent, type FormEvent, type KeyboardEvent, type ReactNode } from 'react';
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router';
import { ApiError, toUserMessage } from '@/api/errors';
import { getUserProfile } from '@/api/userApi';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { Icon } from '@/components/common/Icon';
import { ProfileImage } from '@/components/common/ProfileImage';
import { EmptyState, LoadingState } from '@/components/common/StateViews';
import { BlockDialog } from '@/components/dating/BlockDialog';
import { ReportDialog } from '@/components/dating/ReportDialog';
import { ReportPhotoDialog } from '@/components/dating/ReportPhotoDialog';
import { useAuth } from '@/features/auth/useAuth';
import { approvedImages } from '@/features/media/images';
import { isStoredUpload } from '@/features/media/mediaUrl';
import { isMatchedWith } from '@/features/matches/matchesApi';
import { ConfirmDialog } from '@/components/common/ConfirmDialog';
import { deleteMessage, editMessage, listMessages, markConversationRead, openConversation, sendPhotoMessage } from '@/features/messages/messagesApi';
import { EmojiPicker } from './emoji/EmojiPicker';
import { insertAtSelection } from './emoji/emojiData';
import { rich, t } from '@/i18n';
import { APP_ROUTES } from '@/routes';
import type { ChatMessage } from '@/types/social';
import { cx } from '@/utils/cx';
import { displayName, formatMessageTime, nextPageParam } from '@/utils/format';
import { groupPositions, showsTime, type GroupPosition } from './messageGroups';
import { expirePending, failPending, lastSeenMessageId, mergeMessages, newClientMessageId, settlePending, type PendingMessage } from './messageState';
import { useChat } from './useChat';

const MAX_LENGTH = 2000; // SendMessageDTO @Size(max = 2000)
const SEND_TIMEOUT_MS = 10_000;
const PHOTO_MAX_BYTES = 5 * 1024 * 1024; // FileStorageServiceImpl: 5 MB per file
const PHOTO_TYPES = ['image/jpeg', 'image/png'];

interface MessageBubbleProps {
  mine: boolean;
  time?: string;
  children: ReactNode;
  /** Sending, failed or seen: always shown, also inside a group. */
  status?: string | undefined;
  /** Place in a run of messages from one sender (messageGroups.ts); the time shows once per run. */
  position?: GroupPosition;
  /** A message of mine that is on its way or was refused: styled so it never looks delivered. */
  delivery?: 'sending' | 'failed';
  /** V15: changed after it was sent; "Edited" is always shown, also inside a run. */
  edited?: boolean;
  /** V15: deleted by its sender (only its place remains). */
  deleted?: boolean;
  /** Shown under the bubble (the options for my own message). */
  actions?: ReactNode;
}

function MessageBubble({ mine, time, children, status, position = 'single', delivery, edited, deleted, actions }: MessageBubbleProps) {
  const meta = [status ?? (showsTime(position) ? time : undefined), edited ? t('Edited') : undefined].filter(Boolean).join(' \u00b7 ');
  return (
    <li className={cx('bubble', mine ? 'bubble--mine' : 'bubble--theirs', `bubble--${position}`, delivery && `bubble--${delivery}`, deleted && 'bubble--deleted')}>
      <div className="bubble__content">{children}</div>
      {(meta || actions) && (
        <div className="bubble__footer">
          {meta && <span className="bubble__meta">{meta}</span>}
          {actions}
        </div>
      )}
    </li>
  );
}

export function ChatPanel({ otherUserId }: { otherUserId: number }) {
  const { state: auth } = useAuth();
  const myId = auth.status === 'authenticated' ? auth.session.userId : -1;
  const chat = useChat();
  const { acquire, subscribe, onSendError } = chat;

  const profile = useQuery({
    queryKey: ['user', otherUserId],
    queryFn: ({ signal }) => getUserProfile(otherUserId, signal),
    retry: false,
  });
  const conversation = useQuery({
    queryKey: ['conversation', otherUserId],
    queryFn: ({ signal }) => openConversation(otherUserId, signal),
    staleTime: Infinity, // the endpoint is get-or-create, so the id never changes
    retry: false,
  });
  const conversationId = conversation.data ?? null;

  // Phase 9: after an unmatch the conversation can still be opened and read, but the server refuses new
  // messages (REST and STOMP), so the composer is replaced by a notice. Unknown (loading, error): writable,
  // and the server still decides.
  const matched = useQuery({
    queryKey: ['matches', 'with', otherUserId],
    queryFn: ({ signal }) => isMatchedWith(otherUserId, signal),
    retry: false,
  });
  const readOnly = matched.data === false;

  const history = useInfiniteQuery({
    queryKey: ['messages', conversationId],
    queryFn: ({ pageParam, signal }) => listMessages(conversationId ?? 0, { page: pageParam, size: 20 }, signal),
    initialPageParam: 0,
    getNextPageParam: nextPageParam,
    enabled: conversationId !== null,
  });

  const [live, setLive] = useState<ChatMessage[]>([]);
  const [pending, setPending] = useState<PendingMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [notice, setNotice] = useState<string | null>(null);
  const [reporting, setReporting] = useState(false);
  // V14: the photo (message id) being reported, if any.
  const [reportedPhoto, setReportedPhoto] = useState<number | null>(null);
  const [blocking, setBlocking] = useState(false);
  // V15: my message whose options are open, the one being edited (its text is in the composer) and the one to delete.
  const [optionsFor, setOptionsFor] = useState<number | null>(null);
  const [editing, setEditing] = useState<ChatMessage | null>(null);
  const [deleting, setDeleting] = useState<ChatMessage | null>(null);
  const draftRef = useRef<HTMLTextAreaElement>(null);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [closed, setClosed] = useState(false);
  /** Everything of mine up to this id has been read by the other member (live read receipts, F8). */
  const [readUpTo, setReadUpTo] = useState<number | null>(null);
  const photoInput = useRef<HTMLInputElement>(null);

  const historyMessages = useMemo(() => history.data?.pages.flatMap((page) => page.content) ?? [], [history.data]);
  const messages = useMemo(() => mergeMessages(historyMessages, live), [historyMessages, live]);
  const positions = useMemo(() => groupPositions(messages), [messages]);

  // Keep the socket open while this view is on screen, and listen to this conversation.
  useEffect(() => acquire(), [acquire]);
  useEffect(() => {
    if (conversationId === null) return;
    return subscribe(
      conversationId,
      (message) => setLive((current) => [...current, message]),
      () => {
        // The other member deleted their account or a block removed it: the conversation and its messages are gone.
        setClosed(true);
        void queryClient.invalidateQueries({ queryKey: ['matches'] });
        void queryClient.invalidateQueries({ queryKey: ['conversations'] });
        queryClient.removeQueries({ queryKey: ['messages', conversationId] });
        queryClient.removeQueries({ queryKey: ['conversation', otherUserId] });
      },
      (receipt) => {
        if (receipt.readerId !== myId) setReadUpTo((current) => Math.max(current ?? 0, receipt.lastReadMessageId));
      },
      // Listening from now on (first time or after a reconnect): reload the history for what came before.
      () => void queryClient.invalidateQueries({ queryKey: ['messages', conversationId] }),
    );
  }, [subscribe, conversationId, queryClient, otherUserId, myId]);

  // F8: a refused send is reported on the error queue with the message's id: fail exactly that one, with the reason.
  useEffect(
    () =>
      onSendError((error) => {
        if (error.clientMessageId) setPending((current) => failPending(current, error.clientMessageId ?? '', t(error.message)));
        else setNotice(t(error.message));
      }),
    [onSendError],
  );

  // A pending message is done once the server's copy appears (from the live topic or from history).
  useEffect(() => {
    setPending((current) => {
      if (current.length === 0) return current;
      const next = settlePending(current, messages, myId);
      return next.length === current.length ? current : next;
    });
  }, [messages, myId]);

  useEffect(() => {
    if (!pending.some((item) => item.status === 'sending')) return;
    const id = window.setInterval(() => setPending((current) => expirePending(current, Date.now(), SEND_TIMEOUT_MS)), 1000);
    return () => window.clearInterval(id);
  }, [pending]);

  // F8: mark the other member's messages as read while this conversation is on screen and the tab is visible.
  const latestIncomingId = useMemo(() => messages.reduce((max, message) => (message.senderId !== myId && message.id > max ? message.id : max), 0), [messages, myId]);
  const markedUpTo = useRef(0);
  const [visible, setVisible] = useState(() => typeof document === 'undefined' || document.visibilityState === 'visible');
  useEffect(() => {
    const onVisibility = () => setVisible(document.visibilityState === 'visible');
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, []);
  useEffect(() => {
    if (conversationId === null || !visible || latestIncomingId <= markedUpTo.current) return;
    markedUpTo.current = latestIncomingId;
    markConversationRead(conversationId)
      .then(() => {
        void queryClient.invalidateQueries({ queryKey: ['conversations'] });
      })
      .catch(() => {
        markedUpTo.current = 0; // try again with the next message; reading still works without it
      });
  }, [conversationId, visible, latestIncomingId, queryClient]);

  const photoUpload = useMutation({
    mutationFn: (file: File) => sendPhotoMessage(conversationId ?? 0, file),
    onSuccess: (message) => {
      setLive((current) => [...current, message]); // the topic brings it too; merged by id
      stickToBottom.current = true;
      void queryClient.invalidateQueries({ queryKey: ['conversations'] });
    },
  });

  // V15: the server answers with the message as it is now; the topic brings the same change to both members.
  const edit = useMutation({
    mutationFn: ({ id, content }: { id: number; content: string }) => editMessage(id, content),
    onSuccess: (message) => {
      setLive((current) => [...current, message]);
      stopEditing();
      void queryClient.invalidateQueries({ queryKey: ['conversations'] });
    },
    onError: (error) => setNotice(toUserMessage(error, t("We couldn't change that message."))),
  });

  const remove = useMutation({
    mutationFn: (message: ChatMessage) => deleteMessage(message.id),
    onSuccess: (_, message) => {
      setLive((current) => [...current, { ...message, content: '', isImage: false, deleted: true }]);
      setDeleting(null);
      if (editing?.id === message.id) stopEditing();
      void queryClient.invalidateQueries({ queryKey: ['conversations'] });
    },
  });

  function onPhotoChosen(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = ''; // the same file can be chosen again
    if (!file || conversationId === null || readOnly) return;
    photoUpload.reset();
    if (!PHOTO_TYPES.includes(file.type)) {
      setNotice(t('Only JPG and PNG photos can be sent.'));
      return;
    }
    if (file.size > PHOTO_MAX_BYTES) {
      setNotice(t('That photo is larger than 5 MB.'));
      return;
    }
    setNotice(null);
    photoUpload.mutate(file);
  }

  // Messages that arrived while this view was not subscribed (before the first connect, or while the socket was down)
  // are not replayed: the subscription notice above reloads the history each time the topic is subscribed.

  // Scrolling: stay at the bottom for new messages, keep position when older ones are loaded above.
  const listRef = useRef<HTMLUListElement>(null);
  const stickToBottom = useRef(true);
  const heightBeforeLoad = useRef<number | null>(null);
  useLayoutEffect(() => {
    const element = listRef.current;
    if (!element) return;
    if (heightBeforeLoad.current !== null) {
      element.scrollTop += element.scrollHeight - heightBeforeLoad.current;
      heightBeforeLoad.current = null;
    } else if (stickToBottom.current) {
      element.scrollTop = element.scrollHeight;
    }
  }, [messages.length, pending.length]);

  function onScroll() {
    const element = listRef.current;
    if (element) stickToBottom.current = element.scrollHeight - element.scrollTop - element.clientHeight < 80;
  }

  function loadEarlier() {
    heightBeforeLoad.current = listRef.current?.scrollHeight ?? null;
    void history.fetchNextPage();
  }

  function send(content: string): boolean {
    const text = content.trim();
    if (text === '' || conversationId === null || readOnly) return false;
    if (chat.connection !== 'connected') {
      setNotice(t("You're not connected right now. Your message was not sent."));
      return false;
    }
    const tempId = newClientMessageId();
    try {
      chat.send({ conversationId, content: text, isImage: false, clientMessageId: tempId });
    } catch {
      setNotice(t("We couldn't send your message. Please try again."));
      return false;
    }
    setNotice(null);
    const afterId = messages.at(-1)?.id ?? 0;
    setPending((current) => [...current, { tempId, content: text, createdAt: Date.now(), afterId, status: 'sending' }]);
    stickToBottom.current = true;
    return true;
  }

  function startEditing(message: ChatMessage) {
    setOptionsFor(null);
    setEditing(message);
    setDraft(message.content);
    setNotice(null);
    requestAnimationFrame(() => draftRef.current?.focus());
  }

  function stopEditing() {
    setEditing(null);
    setDraft('');
  }

  function submitDraft() {
    if (editing) {
      const text = draft.trim();
      if (text === '' || edit.isPending) return;
      if (text === editing.content) {
        stopEditing();
        return;
      }
      edit.mutate({ id: editing.id, content: text });
      return;
    }
    if (send(draft)) setDraft('');
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    submitDraft();
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      submitDraft();
    } else if (event.key === 'Escape' && editing) {
      event.preventDefault();
      stopEditing();
    }
  }

  /** Puts the emoji where the caret is (replacing a selection) and keeps the caret after it. */
  function addEmoji(emoji: string) {
    const element = draftRef.current;
    const start = element?.selectionStart ?? draft.length;
    const end = element?.selectionEnd ?? draft.length;
    const next = insertAtSelection(draft, emoji, start, end);
    if (next.text.length > MAX_LENGTH) return;
    setDraft(next.text);
    requestAnimationFrame(() => element?.setSelectionRange(next.caret, next.caret));
  }

  function retry(item: PendingMessage) {
    setPending((current) => current.filter((candidate) => candidate.tempId !== item.tempId));
    send(item.content);
  }

  // Deleted while open (socket notice), or the history is gone (404 since Phase 8: no longer a member).
  const historyGone = history.error instanceof ApiError && history.error.status === 404;
  if (closed || historyGone) {
    return (
      <EmptyState title={t('This conversation is no longer available')}>{rich('The other person has left SoulM, so this conversation and its messages were deleted. {link}', { link: <Link to={APP_ROUTES.conversations}>{t('Back to messages')}</Link> })}</EmptyState>
    );
  }
  if (conversation.isPending) return <LoadingState label={t('Opening conversation')} />;
  if (conversation.isError || profile.isError) {
    const error = conversation.error ?? profile.error;
    const notAvailable = error instanceof ApiError && (error.status === 400 || error.status === 404);
    return (
      <EmptyState title={t("You can't message this person")}>
        {notAvailable ? t('You can only message people you are matched with.') : toUserMessage(error, t("We couldn't open this conversation."))}
      </EmptyState>
    );
  }

  const name = profile.data ? displayName(profile.data) : t('this person');
  const photo = approvedImages(profile.data?.images)[0];
  const offline = chat.connection !== 'connected';
  const failedCount = pending.filter((item) => item.status === 'failed').length;
  const seenId = lastSeenMessageId(messages, myId, readUpTo);

  return (
    <div className="chat">
      <header className="chat__header">
        <Link to={APP_ROUTES.conversations} className="chat__back btn btn--ghost btn--icon" aria-label={t('Back to messages')}>
          <Icon name="back" />
        </Link>
        <Link to={APP_ROUTES.user(otherUserId)} className="chat__who">
          <span className="chat__avatar">
            <ProfileImage src={photo?.imageUrl} alt="" initial={name} />
          </span>
          <span className="chat__name">{name}</span>
        </Link>
        {/* Narrow screens show only the icons; the words stay as the buttons' names. */}
        <Button variant="ghost" className="chat__action" onClick={() => setReporting(true)}>
          <Icon name="flag" />
          <span className="chat__action-label">{t('Report')}</span>
        </Button>
        <Button variant="ghost" className="chat__action" onClick={() => setBlocking(true)}>
          <Icon name="block" />
          <span className="chat__action-label">{t('Block')}</span>
        </Button>
      </header>

      {offline && (
        <div className="chat__banner chat__banner--offline" role="status">
          {chat.connection === 'connecting' ? <span className="btn__spinner" aria-hidden="true" /> : <Icon name="alert" className="icon icon--small" />}
          {chat.connection === 'connecting' ? t('Connecting…') : t('Disconnected. Trying to reconnect…')}
        </div>
      )}

      <ul ref={listRef} className="chat__messages" role="log" aria-label={t('Conversation with {name}', { name })} aria-live="polite" onScroll={onScroll}>
        {history.hasNextPage && (
          <li className="chat__earlier">
            <Button variant="ghost" loading={history.isFetchingNextPage} onClick={loadEarlier}>
              {t('Load earlier messages')}
            </Button>
          </li>
        )}
        {history.isPending && <li className="chat__earlier"><LoadingState label={t('Loading messages')} /></li>}
        {history.isError && (
          <li className="chat__earlier">
            <Alert tone="error">{toUserMessage(history.error, t("We couldn't load the messages."))}</Alert>
            <Button variant="secondary" onClick={() => void history.refetch()}>{t('Try again')}</Button>
          </li>
        )}
        {history.isSuccess && messages.length === 0 && pending.length === 0 && (
          <li className="chat__earlier">
            <p className="form-note">{t('No messages yet. Say hello to {name}.', { name })}</p>
          </li>
        )}
        {messages.map((message, index) => {
          const mine = message.senderId === myId;
          // V15: my own message, not deleted, in a conversation I can still write to (deleting is allowed read-only too).
          const changeable = mine && !message.deleted;
          const optionsOpen = optionsFor === message.id;
          return (
            <MessageBubble
              key={message.id}
              position={positions[index]}
              mine={mine}
              time={formatMessageTime(message.sentAt)}
              status={message.id === seenId ? t('Seen · {date}', { date: formatMessageTime(message.sentAt) }) : undefined}
              edited={!message.deleted && Boolean(message.editedAt)}
              deleted={message.deleted}
              actions={
                changeable ? (
                  <div className="bubble__options">
                    <button
                      type="button"
                      className="bubble__more"
                      aria-label={t('Message options')}
                      aria-expanded={optionsOpen}
                      onClick={() => setOptionsFor(optionsOpen ? null : message.id)}
                    >
                      <span aria-hidden="true">&hellip;</span>
                    </button>
                    {optionsOpen && (
                      <span className="bubble__actions">
                        {!message.isImage && !readOnly && (
                          <button type="button" className="link-button" onClick={() => startEditing(message)}>
                            {t('Edit')}
                          </button>
                        )}
                        <button
                          type="button"
                          className="link-button"
                          onClick={() => {
                            setOptionsFor(null);
                            remove.reset();
                            setDeleting(message);
                          }}
                        >
                          {t('Delete')}
                        </button>
                      </span>
                    )}
                  </div>
                ) : undefined
              }
            >
              {message.deleted ? (
                <span className="bubble__deleted">{t('This message was deleted')}</span>
              ) : /* S6: only a photo this server stored is shown; any other "image" content is shown as text, never fetched. */
              message.isImage && isStoredUpload(message.content) ? (
                <>
                  <ProfileImage src={message.content} alt={t('Photo in the conversation')} initial="" className="bubble__image" />
                  {!mine && conversationId !== null && (
                    <button type="button" className="link-button bubble__report" onClick={() => setReportedPhoto(message.id)}>
                      {t('Report photo')}
                    </button>
                  )}
                </>
              ) : (
                message.content
              )}
            </MessageBubble>
          );
        })}
        {pending.map((item) => (
          <MessageBubble key={item.tempId} mine delivery={item.status === 'sending' ? 'sending' : 'failed'} status={item.status === 'sending' ? t('Sending…') : t('Not delivered')}>
            {item.content}
            {item.status === 'failed' && item.reason && <span className="bubble__reason">{item.reason}</span>}
            {item.status === 'failed' && (
              <>
                {' '}
                <button type="button" className="link-button" onClick={() => retry(item)}>
                  {t('Try again')}
                </button>{' '}
                <button type="button" className="link-button" onClick={() => setPending((c) => c.filter((x) => x.tempId !== item.tempId))}>
                  {t('Dismiss')}
                </button>
              </>
            )}
          </MessageBubble>
        ))}
      </ul>

      {failedCount > 0 && (
        <p className="chat__hint" role="status">
          <Icon name="alert" className="icon icon--small" />
          {t('Some messages weren’t delivered. You may no longer be matched, or the connection dropped.')}
        </p>
      )}
      {notice && <Alert tone="error">{notice}</Alert>}
      {photoUpload.isError && <Alert tone="error">{toUserMessage(photoUpload.error, t("We couldn't send that photo."))}</Alert>}

      {readOnly ? (
        <p className="chat__banner chat__banner--muted" role="status">
          {t('You are no longer matched with {name}. You can read this conversation, but you can’t send new messages.', { name })}
        </p>
      ) : (
        <>
        {editing && (
          <div className="chat__editing" role="status">
            <Icon name="check" className="icon icon--small" />
            <span>{t('Editing your message')}</span>
            <button type="button" className="link-button" onClick={stopEditing}>
              {t('Cancel')}
            </button>
          </div>
        )}
        <form className="chat__composer" onSubmit={onSubmit}>
          <label className="visually-hidden" htmlFor="chat-draft">{t('Message to {name}', { name })}</label>
          <textarea
            ref={draftRef}
            id="chat-draft"
            rows={2}
            maxLength={MAX_LENGTH}
            placeholder={t('Write a message')}
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            onKeyDown={onKeyDown}
          />
          <input
            ref={photoInput}
            type="file"
            accept="image/jpeg,image/png"
            hidden // opened by the Photo button; out of the accessibility tree (a file input is a second button there)
            data-testid="chat-photo-input"
            onChange={onPhotoChosen}
          />
          <EmojiPicker onPick={addEmoji} disabled={conversationId === null} />
          {!editing && (
            <Button type="button" variant="icon" loading={photoUpload.isPending} disabled={conversationId === null} aria-label={t('Attach a photo')} onClick={() => photoInput.current?.click()}>
              {!photoUpload.isPending && <Icon name="photo" />}
            </Button>
          )}
          {editing ? (
            <Button type="submit" className="chat__send" loading={edit.isPending} disabled={draft.trim() === ''}>
              <Icon name="check" />
              <span className="chat__action-label">{t('Save')}</span>
            </Button>
          ) : (
            <Button type="submit" className="chat__send" disabled={draft.trim() === '' || offline}>
              <Icon name="send" />
              <span className="chat__action-label">{t('Send')}</span>
            </Button>
          )}
        </form>
        </>
      )}

      <ConfirmDialog
        open={deleting !== null}
        title={t('Delete this message?')}
        confirmLabel={t('Delete')}
        destructive
        busy={remove.isPending}
        error={remove.isError ? toUserMessage(remove.error, t("We couldn't delete that message.")) : null}
        onConfirm={() => deleting && remove.mutate(deleting)}
        onCancel={() => setDeleting(null)}
      >
        {t('It will be removed for you and {name}. This can’t be undone.', { name })}
      </ConfirmDialog>

      <ReportDialog open={reporting} userId={otherUserId} name={name} onClose={() => setReporting(false)} />
      {conversationId !== null && reportedPhoto !== null && (
        <ReportPhotoDialog open conversationId={conversationId} messageId={reportedPhoto} name={name} onClose={() => setReportedPhoto(null)} />
      )}
      <BlockDialog
        open={blocking}
        userId={otherUserId}
        name={name}
        onClose={() => setBlocking(false)}
        onBlocked={() => navigate(APP_ROUTES.conversations, { replace: true })}
      />
    </div>
  );
}
