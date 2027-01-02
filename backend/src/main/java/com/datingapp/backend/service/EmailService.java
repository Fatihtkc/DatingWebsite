package com.datingapp.backend.service;

import com.datingapp.backend.model.Token;

/** {@code language} is one of {@link Translations}: of the request that asks for the mail, or the member's stored one. */
public interface EmailService {
    void sendTokenEmail(String to, String token, Token.TokenType type, String language);
    void sendOtpEmail(String toEmail, String otp, String language);

    /** Somebody is guessing this account's password, so a login from a new browser needs this code. */
    void sendLoginCodeEmail(String toEmail, String code, String language);

    /** The answer to a ban appeal: the person cannot sign in to read it. */
    void sendAppealDecisionEmail(String toEmail, boolean accepted, String language);
}
