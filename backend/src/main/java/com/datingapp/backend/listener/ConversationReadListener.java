package com.datingapp.backend.listener;

import com.datingapp.backend.records.ConversationReadEvent;

import java.util.Map;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * F8 read receipts: after a "mark as read" commits, the conversation's topic gets
 * {"type": "READ", "conversationId": id, "readerId": member, "lastReadMessageId": id}, so the sender's open chat
 * can show "Seen". Best effort: the read state is stored, so a lost frame only means the sender sees it on reload.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationReadListener {

    public static final String TYPE = "READ";

    private final com.datingapp.backend.websocket.ConversationBroadcaster broadcaster;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void announce(ConversationReadEvent event){
        try{
            broadcaster.send(event.conversationId(), Map.of(
                "type", TYPE,
                "conversationId", event.conversationId(),
                "readerId", event.readerId(),
                "lastReadMessageId", event.lastReadMessageId()));
        } catch (RuntimeException e){
            log.warn("Could not announce the read receipt of conversation {}", event.conversationId());
        }
    }
}
