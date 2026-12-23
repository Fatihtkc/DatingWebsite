package com.datingapp.backend.listener;

import com.datingapp.backend.records.MessageChangedEvent;
import com.datingapp.backend.websocket.ConversationBroadcaster;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * V15: after an edit or a delete commits, the conversation's topic gets
 * {@code {"type": "MESSAGE_UPDATED", "conversationId": id, "message": GetMessageDTO}} or
 * {@code {"type": "MESSAGE_DELETED", "conversationId": id, "messageId": id, "message": GetMessageDTO}} (deleted: true, empty). Best effort, like read receipts: the
 * change is stored, so a lost frame only means the other member sees it when the history is loaded again.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MessageChangeListener {

    public static final String UPDATED = "MESSAGE_UPDATED";
    public static final String DELETED = "MESSAGE_DELETED";

    private final ConversationBroadcaster broadcaster;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void announce(MessageChangedEvent event){
        try{
            broadcaster.send(event.conversationId(), event.frame());
        } catch (RuntimeException e){
            log.warn("Could not announce a message change in conversation {}", event.conversationId());
        }
    }
}
