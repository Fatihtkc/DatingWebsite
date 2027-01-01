import { createContext } from 'react';
import type { SendMessageRequest } from '@/types/social';
import type { ClosedHandler, ConnectionState, MessageHandler, ReadHandler, SendErrorHandler, SubscribedHandler } from './chatSocket';

export interface ChatContextValue {
  connection: ConnectionState;
  lastError: string | null;
  acquire: () => () => void;
  subscribe: (
    conversationId: number,
    handler: MessageHandler,
    onClosed?: ClosedHandler,
    onRead?: ReadHandler,
    onSubscribed?: SubscribedHandler,
  ) => () => void;
  send: (request: SendMessageRequest) => void;
  /** F8: this member's failed sends (from /user/queue/errors). */
  onSendError: (handler: SendErrorHandler) => () => void;
}

export const ChatContext = createContext<ChatContextValue | null>(null);
