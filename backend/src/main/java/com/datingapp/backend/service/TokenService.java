package com.datingapp.backend.service;

import com.datingapp.backend.model.Token;

import java.time.Duration;

public interface TokenService {

    /** 400 INVALID_REQUEST (IllegalArgumentException) for an unknown, expired or used token. */
    void validateToken(String token, Token.TokenType type);

    void invalidateToken(String token);

    /**
     * Stores a reset token when an account with this (normalised) e-mail exists: a member who is not deleted, a
     * moderator or a manager (F12; members only before). Found through the account e-mail registry, so one
     * address names exactly one account. True if one was stored (Phase 10: only then is a link mailed).
     */
    boolean createPasswordResetToken(String email, String token, Duration duration);

    /**
     * Sets the new password of the token's account, ends every session of it (token version and refresh tokens)
     * and removes every pending reset token of that account. One use only.
     */
    void resetPassword(String token, String newPassword);
}
