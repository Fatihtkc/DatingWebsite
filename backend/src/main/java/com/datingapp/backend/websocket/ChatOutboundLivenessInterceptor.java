package com.datingapp.backend.websocket;

import lombok.RequiredArgsConstructor;

import org.springframework.lang.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

/**
 * Drops MESSAGE frames (conversation frames, send errors) on their way to a session whose account no longer accepts
 * its token: changed password, reset, ban, e-mail change or deleted account (audit 2026-12-22). Subscriptions made
 * before the change would otherwise keep delivering every new message. Other frames (CONNECTED, ERROR, RECEIPT)
 * pass, so a refusal can still be reported.
 */
@Component
@RequiredArgsConstructor
public class ChatOutboundLivenessInterceptor implements ChannelInterceptor {

    private final ChatSessionLiveness liveness;

    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel){
        if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) != SimpMessageType.MESSAGE){
            return message;
        }
        return liveness.mayReceive(SimpMessageHeaderAccessor.getSessionId(message.getHeaders())) ? message : null;
    }
}
