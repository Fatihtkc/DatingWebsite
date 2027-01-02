package com.datingapp.backend.listener;

import com.datingapp.backend.service.Translations;
import com.datingapp.backend.records.NotificationPushEvent;
import com.datingapp.backend.service.PushNotificationService;

import lombok.RequiredArgsConstructor;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends a push only after the transaction that wrote the notification has committed (Phase 9, root F5): the
 * event is published by NotificationService.notify, which always runs inside that transaction, so a rollback
 * sends nothing. Async, so the request does not wait for Firebase, and so that forgetting an invalid token runs
 * in a transaction of its own instead of the one that has already committed. Since V12 every registered device
 * of the member gets it; one device's failure does not stop the others.
 */
@Component
@RequiredArgsConstructor
public class NotificationPushEventListener {

    private final PushNotificationService pushService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handle(NotificationPushEvent event){
        if (event.fcmTokens() == null){
            return;
        }
        for (String token : event.fcmTokens()){
            if (token != null && !token.isBlank()){
                pushService.send(event.userId(), token, Translations.notification(event.language(), event.title()),
                    Translations.notification(event.language(), event.body()), event.relatedEntityId());
            }
        }
    }
}
