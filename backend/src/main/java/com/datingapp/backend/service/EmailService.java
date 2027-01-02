package com.datingapp.backend.service;

import com.datingapp.backend.model.Token;

public interface EmailService {
    void sendTokenEmail(String to, String token, Token.TokenType type);
    void sendOtpEmail(String toEmail, String otp);

    /** Somebody is guessing this account's password, so a login from a new browser needs this code. */
    void sendLoginCodeEmail(String toEmail, String code);
}
