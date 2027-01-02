import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs';
import { z } from 'zod';
import { env } from '@/config/env';
import { getValidAccessToken } from '@/features/auth/sessionManager';
import { t } from '@/i18n';
import type { ChatError, ChatMessage, SendMessageRequest } from '@/types/social';

export type ConnectionState = 'connecting' | 'connected' | 'disconnected';
export type MessageHandler = (message: ChatMessage) => void;

export interface ChatSnapshot {
  connection: ConnectionState;
  lastError: string | null;
}

const chatMessageSchema = z.object({
  id: z.number(),
  conversationId: z.number(),
  senderId: z.number(),
  content: z.string(),
  sentAt: z.string(),
  isImage: z.boolean().nullable(),
  isRead: z.boolean().nullable(),
  clientMessageId: z.string().nullable().optional(),
  editedAt: z.string().nullable().optional(),
  deleted: z.boolean().optional(),
});

export type ClosedHandler = () => void;
export type ReadReceipt = { readerId: number; lastReadMessageId: number };
export type ReadHandler = (receipt: ReadReceipt) => void;
export type SendErrorHandler = (error: ChatError) => void;
/**
 * Called each time this view's topic subscription becomes active: when it is first made and after every reconnect.
 * Messages sent before that moment never reach this view over the socket (the history may have been read earlier,
 * or the socket was down), so the view reloads its history then. A slow handshake made this visible: Firefox took
 * about 2 s to open the socket, and a message sent meanwhile was missing until a reload.
 */
export type SubscribedHandler = () => void;

const conversationDeletedSchema = z.object({ type: z.literal('CONVERSATION_DELETED'), conversationId: z.number() });
/** V15: an edit or a delete; either way the frame carries the message as it is now. */
const messageChangeSchema = z.object({
  type: z.enum(['MESSAGE_UPDATED', 'MESSAGE_DELETED']),
  conversationId: z.number(),
  message: chatMessageSchema,
});
const readReceiptSchema = z.object({ type: z.literal('READ'), conversationId: z.number(), readerId: z.number(), lastReadMessageId: z.number() });
const chatErrorSchema = z.object({ code: z.string(), message: z.string(), clientMessageId: z.string().nullable() });

/** The destination of the member's own send errors (F8). */
export const ERROR_QUEUE = '/user/queue/errors';

export type ConversationFrame =
  | { kind: 'message'; message: ChatMessage }
  | { kind: 'deleted' }
  | { kind: 'read'; receipt: ReadReceipt }
  | null;

/**
 * A frame on /topic/conversations/{id} is a GetMessageDTO; since Phase 8 the notice
 * {type: "CONVERSATION_DELETED", conversationId} (the other member deleted their account or a block removed the
 * conversation; the history then answers 404); since F8 a read receipt {type: "READ", conversationId, readerId,
 * lastReadMessageId}; since V15 {type: "MESSAGE_UPDATED" | "MESSAGE_DELETED", conversationId, message} with the
 * message as it is now (edited, or deleted with empty content), delivered like a new message and merged by id.
 * Anything else is ignored.
 */
export function parseConversationFrame(body: string, conversationId: number): ConversationFrame {
  let json: unknown;
  try {
    json = JSON.parse(body);
  } catch {
    return null;
  }
  const deleted = conversationDeletedSchema.safeParse(json);
  if (deleted.success) return deleted.data.conversationId === conversationId ? { kind: 'deleted' } : null;
  const read = readReceiptSchema.safeParse(json);
  if (read.success) {
    return read.data.conversationId === conversationId
      ? { kind: 'read', receipt: { readerId: read.data.readerId, lastReadMessageId: read.data.lastReadMessageId } }
      : null;
  }
  const change = messageChangeSchema.safeParse(json);
  if (change.success) return change.data.conversationId === conversationId ? { kind: 'message', message: change.data.message } : null;
  const message = chatMessageSchema.safeParse(json);
  return message.success ? { kind: 'message', message: message.data } : null;
}

/** A frame on /user/queue/errors (ChatErrorDTO), or null when it is not one. */
export function parseChatError(body: string): ChatError | null {
  try {
    const parsed = chatErrorSchema.safeParse(JSON.parse(body));
    return parsed.success ? parsed.data : null;
  } catch {
    return null;
  }
}

/** SockJS registers a raw WebSocket at <endpoint>/websocket, so sockjs-client is not needed. */
export function toWebSocketUrl(apiBaseUrl: string): string {
  return `${apiBaseUrl.replace(/^http/i, 'ws')}/chat/websocket`;
}

interface Entry {
  handlers: Set<MessageHandler>;
  closedHandlers: Set<ClosedHandler>;
  readHandlers: Set<ReadHandler>;
  subscribedHandlers: Set<SubscribedHandler>;
  stomp: StompSubscription | null;
}

/**
 * One STOMP connection for the signed-in session, shared by every conversation view.
 *
 * Contract (WebSocketConfig, StompAuthChannelInterceptor, WebSocketMessageController):
 *  - CONNECT must carry a valid `Authorization: Bearer <jwt>`; the token is checked once, so a fresh
 *    one is fetched before every (re)connect.
 *  - SUBSCRIBE is allowed only to /topic/conversations/{id} and only for members.
 *  - SEND goes to /app/sendMessage, limited to 20 messages per 10 s per user.
 *  - F8: a refused send comes back on the member's own /user/queue/errors (ChatErrorDTO, with the message's
 *    clientMessageId), and the connection stays open. Only member accounts may connect.
 * Interceptor failures (bad token, forbidden subscription) come back as STOMP ERROR frames.
 */
export class ChatSocket {
  private readonly client: Client;
  private readonly entries = new Map<number, Entry>();
  private readonly listeners = new Set<() => void>();
  private readonly errorHandlers = new Set<SendErrorHandler>();
  private refCount = 0;
  private snapshot: ChatSnapshot = { connection: 'disconnected', lastError: null };

  constructor() {
    this.client = new Client({
      brokerURL: toWebSocketUrl(env.apiBaseUrl),
      reconnectDelay: 4000,
      beforeConnect: async (client) => {
        this.update({ connection: 'connecting' });
        let token: string | null = null;
        try {
          token = await getValidAccessToken();
        } catch {
          // Could not renew (offline). Connect without a token; the server refuses and the normal retry follows.
        }
        client.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {};
      },
      onConnect: () => {
        this.update({ connection: 'connected', lastError: null });
        this.client.subscribe(ERROR_QUEUE, (frame) => {
          const error = parseChatError(frame.body);
          if (error) for (const handler of this.errorHandlers) handler(error);
        });
        for (const id of this.entries.keys()) this.ensureSubscribed(id);
      },
      onStompError: (frame) => {
        this.update({ lastError: frame.headers['message'] ?? t('The chat connection reported an error.') });
      },
      onWebSocketClose: () => {
        for (const entry of this.entries.values()) entry.stomp = null; // subscriptions die with the socket
        this.update({ connection: this.client.active ? 'connecting' : 'disconnected' });
      },
    });
  }

  readonly onChange = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  readonly getSnapshot = (): ChatSnapshot => this.snapshot;

  /** Keeps the connection open until the returned function is called. Reference counted. */
  readonly acquire = (): (() => void) => {
    this.refCount += 1;
    if (this.refCount === 1) this.client.activate();
    let released = false;
    return () => {
      if (released) return;
      released = true;
      this.refCount -= 1;
      if (this.refCount === 0) void this.client.deactivate();
    };
  };

  /** Send failures of this member (F8). Returns the function that stops listening. */
  readonly onSendError = (handler: SendErrorHandler): (() => void) => {
    this.errorHandlers.add(handler);
    return () => {
      this.errorHandlers.delete(handler);
    };
  };

  readonly subscribe = (
    conversationId: number,
    handler: MessageHandler,
    onClosed?: ClosedHandler,
    onRead?: ReadHandler,
    onSubscribed?: SubscribedHandler,
  ): (() => void) => {
    let entry = this.entries.get(conversationId);
    if (!entry) {
      entry = { handlers: new Set(), closedHandlers: new Set(), readHandlers: new Set(), subscribedHandlers: new Set(), stomp: null };
      this.entries.set(conversationId, entry);
    }
    entry.handlers.add(handler);
    if (onClosed) entry.closedHandlers.add(onClosed);
    if (onRead) entry.readHandlers.add(onRead);
    if (onSubscribed) entry.subscribedHandlers.add(onSubscribed);
    // Another view already holds the topic: this one is covered from now on.
    if (entry.stomp) onSubscribed?.();
    else this.ensureSubscribed(conversationId);

    return () => {
      const current = this.entries.get(conversationId);
      if (!current) return;
      current.handlers.delete(handler);
      if (onClosed) current.closedHandlers.delete(onClosed);
      if (onRead) current.readHandlers.delete(onRead);
      if (onSubscribed) current.subscribedHandlers.delete(onSubscribed);
      if (current.handlers.size === 0) {
        try {
          current.stomp?.unsubscribe();
        } catch {
          // the socket is already gone
        }
        this.entries.delete(conversationId);
      }
    };
  };

  /** Throws when not connected. Success only means "handed to the socket", not "saved". */
  readonly send = (request: SendMessageRequest): void => {
    if (!this.client.connected) throw new Error('Not connected.');
    this.client.publish({
      destination: '/app/sendMessage',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(request),
    });
  };

  readonly shutdown = (): void => {
    this.refCount = 0;
    void this.client.deactivate();
  };

  private ensureSubscribed(conversationId: number): void {
    const entry = this.entries.get(conversationId);
    if (!entry || entry.stomp || !this.client.connected) return;
    entry.stomp = this.client.subscribe(`/topic/conversations/${conversationId}`, (frame) => this.dispatch(conversationId, frame));
    for (const handler of entry.subscribedHandlers) handler();
  }

  private dispatch(conversationId: number, frame: IMessage): void {
    const parsed = parseConversationFrame(frame.body, conversationId);
    const entry = this.entries.get(conversationId);
    if (!parsed || !entry) return;
    if (parsed.kind === 'deleted') {
      for (const handler of entry.closedHandlers) handler();
      return;
    }
    if (parsed.kind === 'read') {
      for (const handler of entry.readHandlers) handler(parsed.receipt);
      return;
    }
    for (const handler of entry.handlers) handler(parsed.message);
  }

  private update(patch: Partial<ChatSnapshot>): void {
    this.snapshot = { ...this.snapshot, ...patch };
    for (const listener of this.listeners) listener();
  }
}
