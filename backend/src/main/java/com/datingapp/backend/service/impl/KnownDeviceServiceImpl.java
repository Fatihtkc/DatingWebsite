package com.datingapp.backend.service.impl;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.security.SessionCookies;
import com.datingapp.backend.security.Tokens;
import com.datingapp.backend.service.KnownDeviceService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class KnownDeviceServiceImpl implements KnownDeviceService {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    public boolean isKnown(String deviceToken, Role type, Long id){
        return isToken(deviceToken) && !jdbc.queryForList(
            "SELECT 1 FROM known_devices WHERE token_hash = ? AND account_type = ? AND account_id = ? AND expires_at > ?",
            Tokens.sha256(deviceToken), type.name(), id, LocalDateTime.now(clock)).isEmpty();
    }

    @Override
    public String remember(String deviceToken, Role type, Long id){
        String token = isToken(deviceToken) ? deviceToken : Tokens.random();
        jdbc.update("""
            INSERT INTO known_devices (token_hash, account_type, account_id, expires_at) VALUES (?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE expires_at = VALUES(expires_at)
            """, Tokens.sha256(token), type.name(), id, LocalDateTime.now(clock).plus(SessionCookies.DEVICE_TTL));
        return token;
    }

    private static boolean isToken(String value){
        return value != null && value.matches("[A-Za-z0-9_-]{43}");
    }
}
