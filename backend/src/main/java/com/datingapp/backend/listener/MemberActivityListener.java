package com.datingapp.backend.listener;

import com.datingapp.backend.records.MemberActiveEvent;
import com.datingapp.backend.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Keeps users.last_active_at (V18) and users.language (V22). After the commit and on its own: a session renewal holds its refresh token row,
 * and locking the member row as well would be the opposite order of an account deletion (a deadlock).
 */
@Component
@RequiredArgsConstructor
public class MemberActivityListener {

    private final UserRepository userRepository;
    private final Clock clock;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void markActive(MemberActiveEvent event){
        LocalDateTime now = LocalDateTime.now(clock);
        userRepository.markActive(event.userId(), now, now.minusHours(1));
        userRepository.setLanguage(event.userId(), event.language());
    }
}
