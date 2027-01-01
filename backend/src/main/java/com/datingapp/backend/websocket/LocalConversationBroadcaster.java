package com.datingapp.backend.websocket;

import org.springframework.messaging.simp.SimpMessagingTemplate;

/** This instance's broker (the default; correct with one instance). */
public class LocalConversationBroadcaster implements ConversationBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    public LocalConversationBroadcaster(SimpMessagingTemplate messagingTemplate){
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void send(Long conversationId, Object payload){
        messagingTemplate.convertAndSend(TOPIC_PREFIX + conversationId, payload);
    }
}
