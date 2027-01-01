package com.datingapp.backend.listener;

import com.datingapp.backend.records.ConversationsDeletedEvent;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * After an account deletion commits, tells everyone still subscribed to one of its conversations that the
 * conversation is gone (Phase 8), so an open chat closes instead of waiting for messages that cannot come.
 * Frame on /topic/conversations/{id}: {"type": "CONVERSATION_DELETED", "conversationId": id}. Best effort: the
 * data is already gone, so a lost notice only means the other person finds out on the next request (404).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationsDeletedListener {

    public static final String TYPE = "CONVERSATION_DELETED";

    private final com.datingapp.backend.websocket.ConversationBroadcaster broadcaster;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void announce(ConversationsDeletedEvent event){
        for (Long id : event.conversationIds()){
            try{
                broadcaster.send(id, Map.of("type", TYPE, "conversationId", id));
            } catch (RuntimeException e){
                log.warn("Could not announce the deletion of conversation {}", id);
            }
        }
    }
}
