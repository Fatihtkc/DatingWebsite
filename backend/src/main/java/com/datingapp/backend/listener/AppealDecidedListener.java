package com.datingapp.backend.listener;

import com.datingapp.backend.records.AppealDecidedEvent;
import com.datingapp.backend.service.EmailService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Mails the answer to a ban appeal once it is stored. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppealDecidedListener {

    private final EmailService emailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void mail(AppealDecidedEvent event){
        try {
            emailService.sendAppealDecisionEmail(event.email(), event.accepted(), event.language());
        } catch (MailException e){
            log.warn("The answer to a ban appeal could not be e-mailed: {}", e.getClass().getSimpleName());
        }
    }
}
