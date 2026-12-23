package com.datingapp.backend.config;

import com.datingapp.backend.repository.LoginAttemptRepository;
import com.datingapp.backend.repository.TokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Nightly at 03:00: login attempts older than a day, expired password-reset tokens (F12) and device codes (V13). */
@Component
public class LoginAttemptCleanupTask{

    private final LoginAttemptRepository repository;
    private final TokenRepository tokenRepository;
    private final com.datingapp.backend.repository.PushDeviceChallengeRepository challengeRepository;

    public LoginAttemptCleanupTask(LoginAttemptRepository repository, TokenRepository tokenRepository,
            com.datingapp.backend.repository.PushDeviceChallengeRepository challengeRepository){
        this.repository = repository;
        this.tokenRepository = tokenRepository;
        this.challengeRepository = challengeRepository;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanup(){
        LocalDateTime now = LocalDateTime.now();
        repository.deleteOlderThan(now.minusDays(1));
        tokenRepository.deleteExpiredBefore(now);
        challengeRepository.deleteExpiredBefore(now); // V13: unused device codes
    }
}
