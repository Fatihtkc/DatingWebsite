package com.datingapp.backend.service.impl;

import com.datingapp.backend.security.Tokens;
import com.datingapp.backend.model.LoginAttempt;
import com.datingapp.backend.repository.LoginAttemptRepository;
import com.datingapp.backend.service.LoginAttemptService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor 
public class LoginAttemptServiceImpl implements LoginAttemptService {

    private final LoginAttemptRepository repository;

    @Value("${app.security.max-failed-attempts:5}")
    private int maxFailedAttempts;

    @Value("${app.security.lockout-window-minutes:15}")
    private int lockoutWindowMinutes;

    /** Failures for one e-mail, from everywhere together, that look like somebody guessing. */
    @Value("${app.security.attack-threshold:20}")
    private int attackThreshold;

    @Override
    @Transactional
    public void recordAttempt(String email, String source, String ip, boolean successful){
        LocalDateTime now = LocalDateTime.now();

        repository.save(new LoginAttempt(null, email, "EMAIL", now, successful));
        repository.save(new LoginAttempt(null, ip, "IP", now, successful));

        if(successful){
            // The count for the e-mail stays: whoever is guessing has not stopped because the owner logged in.
            repository.clearAttempts(pair(email, source));
        } else {
            repository.save(new LoginAttempt(null, pair(email, source), "EMAIL_SOURCE", now, false));
        }
    }

    @Override
    public boolean isLocked(String email, String source, String ip){
        return repository.countRecentFailures(pair(email, source), since()) >= maxFailedAttempts
            || repository.countRecentFailures(ip, since()) >= maxFailedAttempts * 3L;
    }

    @Override
    public boolean isUnderAttack(String email){
        return repository.countRecentFailures(email, since()) >= attackThreshold;
    }

    private LocalDateTime since(){
        return LocalDateTime.now().minusMinutes(lockoutWindowMinutes);
    }

    private static String pair(String email, String source){
        return Tokens.sha256(email + "|" + source);
    }
}
