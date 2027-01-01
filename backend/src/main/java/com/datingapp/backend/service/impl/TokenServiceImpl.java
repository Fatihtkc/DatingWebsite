package com.datingapp.backend.service.impl;

import com.datingapp.backend.exception.BadRequestException;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.model.AccountEmail;
import com.datingapp.backend.model.Token;
import com.datingapp.backend.model.User;
import com.datingapp.backend.repository.AccountEmailRepository;
import com.datingapp.backend.repository.ManagerRepository;
import com.datingapp.backend.repository.ModeratorRepository;
import com.datingapp.backend.repository.TokenRepository;
import com.datingapp.backend.repository.UserRepository;
import com.datingapp.backend.service.RefreshTokenService;
import com.datingapp.backend.service.TokenService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;

import lombok.RequiredArgsConstructor;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TokenServiceImpl implements TokenService {

    private final TokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final ModeratorRepository moderatorRepository;
    private final ManagerRepository managerRepository;
    private final AccountEmailRepository accountEmailRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    @Override
    @Transactional
    public void validateToken(String token, Token.TokenType type){
        // Read-write on purpose (F13): the lookup is SELECT ... FOR UPDATE, which MySQL refuses in a read-only transaction.
        usable(token, type).orElseThrow(() -> new BadRequestException("The token is invalid or has expired."));
    }

    @Override
    @Transactional
    public void invalidateToken(String hashToken){
        tokenRepository.deleteById(hashToken);
    }

    @Override
    @Transactional
    public void resetPassword(String token, String newPassword){

        Token stored = usable(token, Token.TokenType.PASSWORD_RESET)
            .orElseThrow(() -> new BadRequestException("The token is invalid or has expired."));

        Role type = stored.getAccountType() != null ? stored.getAccountType() : Role.USER;
        Long id = stored.getAccountId() != null ? stored.getAccountId() : stored.getUser().getId();
        String encoded = passwordEncoder.encode(newPassword);

        // Every session of exactly this account ends: access tokens by version, refresh tokens by account.
        switch (type){
            case USER -> {
                User user = stored.getUser() != null ? stored.getUser() : userRepository.findById(id).orElseThrow(this::gone);
                if (user.isDeleted()){
                    throw gone();
                }
                user.setPassword(encoded);
                user.incrementTokenVersion();
                userRepository.save(user);
            }
            case MODERATOR -> moderatorRepository.findById(id).ifPresentOrElse(moderator -> {
                moderator.setPassword(encoded);
                moderator.incrementTokenVersion();
                moderatorRepository.save(moderator);
            }, () -> { throw gone(); });
            case MANAGER -> managerRepository.findById(id).ifPresentOrElse(manager -> {
                manager.setPassword(encoded);
                manager.incrementTokenVersion();
                managerRepository.save(manager);
            }, () -> { throw gone(); });
        }

        refreshTokenService.revokeAllForAccount(type, id);
        tokenRepository.delete(stored);
        tokenRepository.deleteByAccount(type, id); // any other link mailed to this account stops working too
    }

    @Override
    @Transactional
    public boolean createPasswordResetToken(String email, String token, Duration duration){

        Optional<AccountEmail> account = accountEmailRepository.findById(email).filter(this::accountExists);
        if (account.isEmpty()){
            return false;
        }

        Token t = new Token();
        t.setHashToken(hash(token));
        t.setType(Token.TokenType.PASSWORD_RESET);
        t.setAccountType(account.get().getAccountType());
        t.setAccountId(account.get().getAccountId());
        if (account.get().getAccountType() == Role.USER){
            t.setUser(userRepository.getReferenceById(account.get().getAccountId()));
        }
        t.setExpiryDate(LocalDateTime.now().plus(duration));
        tokenRepository.save(t);
        return true;
    }

    private boolean accountExists(AccountEmail account){
        return switch (account.getAccountType()){
            case USER -> userRepository.findById(account.getAccountId()).filter(user -> !user.isDeleted()).isPresent();
            case MODERATOR -> moderatorRepository.existsById(account.getAccountId());
            case MANAGER -> managerRepository.existsById(account.getAccountId());
        };
    }

    /** The stored, unexpired token, locked until commit (one use only). */
    private Optional<Token> usable(String token, Token.TokenType type){
        LocalDateTime now = LocalDateTime.now();
        return tokenRepository.findByHashTokenAndTypeForUpdate(hash(token), type).filter(t -> t.getExpiryDate().isAfter(now));
    }

    /** The account behind a token is gone: the same answer as an invalid token. */
    private IllegalArgumentException gone(){
        return new BadRequestException("The token is invalid or has expired.");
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
