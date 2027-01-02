package com.datingapp.backend.service.impl;

import com.datingapp.backend.service.Translations;
import org.springframework.context.ApplicationEventPublisher;
import com.datingapp.backend.records.MemberActiveEvent;
import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.RefreshToken;
import com.datingapp.backend.repository.RefreshTokenRepository;
import com.datingapp.backend.security.CustomUserDetails;
import com.datingapp.backend.security.JwtUtil;
import com.datingapp.backend.service.CustomUserDetailsService;
import com.datingapp.backend.service.RefreshTokenService;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenServiceImpl implements RefreshTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository repository;
    private final JwtUtil jwtUtil;
    private final CustomUserDetailsService userDetailsService;
    private final ApplicationEventPublisher events;

    @Value("${jwt.refresh-token-ttl}")
    private Duration refreshTokenTtl;

    @Override
    @Transactional
    public String create(CustomUserDetails account){
        return issue(account, UUID.randomUUID().toString());
    }

    @Override
    // noRollbackFor is essential: the family revocations below must be committed even though the call fails.
    // Every failure throws the same InvalidRefreshTokenException (one code, one message); the reason is only logged.
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthTokens refresh(String rawToken){

        // Locked for the rest of the transaction: two concurrent refreshes with one token cannot both rotate it.
        RefreshToken stored = repository.findByTokenHashForUpdate(hash(rawToken))
                .orElseThrow(() -> rejected("unknown token", null));

        if(stored.isRevoked()){
            repository.revokeFamily(stored.getFamilyId());
            throw rejected("reuse of a revoked token, family revoked", stored);
        }

        if(stored.getExpiryDate().isBefore(LocalDateTime.now())){
            throw rejected("expired token", stored);
        }

        if(stored.getAccountType() == null || stored.getAccountId() == null){
            // Issued before Phase 5 (V3 revoked these; this is a second line of defence).
            repository.revokeFamily(stored.getFamilyId());
            throw rejected("token not bound to an account, family revoked", stored);
        }

        // Exactly the account the token was issued to, from its own table: never "the first table with this e-mail".
        Optional<CustomUserDetails> found = userDetailsService.loadAccount(stored.getAccountType(), stored.getAccountId());

        if(found.isEmpty()){
            repository.revokeFamily(stored.getFamilyId());
            throw rejected("account no longer exists, family revoked", stored);
        }

        CustomUserDetails account = found.get();

        if(!stored.getSubject().equals(account.getEmail())){
            repository.revokeFamily(stored.getFamilyId());
            throw rejected("account e-mail changed, family revoked", stored);
        }

        if(!account.isAccountNonLocked()){
            repository.revokeFamily(stored.getFamilyId());
            throw rejected("account locked, family revoked", stored);
        }

        stored.setRevoked(true);
        repository.save(stored);

        String newRefresh = issue(account, stored.getFamilyId());
        String newAccess = jwtUtil.generateJwtToken(account);

        return new AuthTokens(account.getId(), account.getUsername(), newAccess, newRefresh, account.getRole());
    }

    /** Logs why a refresh was refused (token id and family only, never the token, its hash or the e-mail). */
    private static InvalidRefreshTokenException rejected(String reason, RefreshToken stored){
        if(stored == null){
            log.info("Refresh refused: {}", reason);
        } else {
            log.info("Refresh refused: {} (token id {}, family {})", reason, stored.getId(), stored.getFamilyId());
        }
        return new InvalidRefreshTokenException();
    }

    @Override
    @Transactional
    public void revoke(String rawToken){
        repository.findByTokenHash(hash(rawToken)).ifPresent(t -> {repository.revokeFamily(t.getFamilyId());});
    }

    @Override
    @Transactional
    public void revokeAllForAccount(Role accountType, Long accountId){
        repository.revokeAllForAccount(accountType, accountId);
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanup(){
        repository.deleteExpired(LocalDateTime.now());
    }

    private String issue(CustomUserDetails account, String familyId){
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken rt = new RefreshToken();
        rt.setTokenHash(hash(raw));
        rt.setSubject(account.getEmail());
        rt.setAccountType(account.getRole());
        rt.setAccountId(account.getId());
        rt.setFamilyId(familyId);
        rt.setExpiryDate(LocalDateTime.now().plus(refreshTokenTtl));
        repository.save(rt);

        if(account.getRole() == Role.USER){
            events.publishEvent(new MemberActiveEvent(account.getId(), Translations.requested()));
        }

        return raw;
    }

    private String hash(String raw){
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e){
            throw new IllegalStateException(e);
        }
    }
}